package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.promoter.domain.Industry;
import cn.merchant.promoter.domain.Welcome;
import cn.merchant.promoter.domain.gateway.IndustryGateway;
import cn.merchant.promoter.infrastructure.persistence.mapper.IndustryMapper;
import cn.merchant.promoter.infrastructure.persistence.mapper.IndustryMapper.IndustryRow;
import cn.merchant.promoter.infrastructure.persistence.mapper.IndustryMapper.RuleRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisIndustryGateway implements IndustryGateway {
    private final IndustryMapper mapper;
    private final ObjectMapper json;

    public MyBatisIndustryGateway(IndustryMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    @Override public List<Industry> list() {
        boolean promotions = mapper.promotionTableCount() > 0;
        return mapper.list(promotions).stream().map(row -> industry(row, promotions)).toList();
    }

    @Override public Optional<Industry> find(String code) {
        boolean promotions = mapper.promotionTableCount() > 0;
        return Optional.ofNullable(mapper.find(code, promotions)).map(row -> industry(row, promotions));
    }

    @Override public Optional<Industry> lock(String code) {
        return mapper.lock(code) == null ? Optional.empty() : find(code);
    }

    @Override public void advance(String code) {
        mapper.advance(code);
    }

    @Override public Optional<Welcome.Rule> staffOverride(String code, String staff) {
        return rule(() -> mapper.staffOverride(code, staff.getBytes(StandardCharsets.UTF_8)));
    }

    @Override public Optional<Welcome.Rule> staffDefault(String staff) {
        return rule(() -> mapper.staffDefault(staff.getBytes(StandardCharsets.UTF_8)));
    }

    private static Industry industry(IndustryRow row, boolean promotions) {
        return new Industry(row.code(), row.name(), row.pitch(), row.version(), row.enabled() == 1,
                row.deletedCode() != null, row.staffIds(), row.groupId(), row.sequence(),
                new Welcome(row.welcomeText(), row.image()), promotions, row.promotionId());
    }

    private Optional<Welcome.Rule> rule(Supplier<RuleRow> read) {
        try {
            RuleRow row = read.get();
            if (row == null) return Optional.empty();
            boolean enabled = row.enabled() != 0;
            return Optional.of(new Welcome.Rule(enabled, enabled ? json.readValue(row.partsJson(), String[].class) : null));
        } catch (JsonProcessingException malformed) {
            throw Welcome.invalid();
        } catch (BadSqlGrammarException failure) {
            // Only a missing optional table during a rolling upgrade permits fallback.
            if ("42S02".equals(failure.getSQLException().getSQLState())) return Optional.empty();
            throw failure;
        }
    }
}
