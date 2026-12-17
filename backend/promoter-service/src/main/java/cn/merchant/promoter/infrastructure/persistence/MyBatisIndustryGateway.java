package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.promoter.domain.ClaimContext;
import cn.merchant.promoter.domain.Industry;
import cn.merchant.promoter.domain.Problem;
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

    @Override public ClaimContext context(String id, String code, String request, Integer expectedVersion) {
        var rows = mapper.context(id, code, request);
        if (rows.isEmpty()) throw new Problem(401, "请重新登录。");
        var first = rows.getFirst();
        if (first.enabled() != 1) throw new Problem(403, "当前地推账号已停用。");
        if (first.industryNo() == null || first.available() != 1) throw Industry.unavailable();
        if (expectedVersion != null && !expectedVersion.equals(first.version()))
            throw new Problem(409, "推广配置已更新，请核对最新话术后重新领码。", "PROMOTION_CHANGED");
        if (first.promotionId() == null) throw new Problem(404, "该行业尚未配置推广码。");
        var staff = rows.stream().map(IndustryMapper.ContextRow::staffId).filter(java.util.Objects::nonNull).toList();
        if (staff.isEmpty()) throw new Problem(409, "该行业暂无可用客服，请联系运营核对客服名单。");
        return new ClaimContext(first.promoterNo(), first.previousKey(),
                new ClaimContext.Configuration(code, first.industryNo(), first.version(), staff));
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
