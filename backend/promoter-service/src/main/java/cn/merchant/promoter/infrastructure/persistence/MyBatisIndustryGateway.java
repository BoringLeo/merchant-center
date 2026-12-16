package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.promoter.domain.Industry;
import cn.merchant.promoter.domain.Welcome;
import cn.merchant.promoter.domain.gateway.IndustryGateway;
import cn.merchant.promoter.infrastructure.persistence.mapper.IndustryMapper;
import cn.merchant.promoter.infrastructure.persistence.mapper.IndustryMapper.IndustryRow;
import cn.merchant.promoter.infrastructure.persistence.mapper.IndustryMapper.RuleRow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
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

    @Override public List<Welcome.Staff> activeStaff(Industry industry) {
        return mapper.activeStaff(industry.code(), industry.configuredStaff()).stream()
                .map(row -> new Welcome.Staff(row.staffId(), snapshot(row, industry.welcome()))).toList();
    }

    private static Industry industry(IndustryRow row, boolean promotions) {
        return new Industry(row.code(), row.name(), row.pitch(), row.version(), row.enabled() == 1,
                row.deletedCode() != null, row.staffIds(), row.groupId(),
                new Welcome(row.welcomeText(), row.image()), promotions, row.promotionId());
    }

    private Welcome snapshot(RuleRow row, Welcome fallback) {
        if (row.enabled() == null) return fallback;
        try {
            boolean enabled = row.enabled() != 0;
            String[] parts = enabled ? json.readValue(row.partsJson(), String[].class) : null;
            return new Welcome.Rule(enabled, parts).apply(fallback);
        } catch (JsonProcessingException malformed) {
            throw Welcome.invalid();
        }
    }
}
