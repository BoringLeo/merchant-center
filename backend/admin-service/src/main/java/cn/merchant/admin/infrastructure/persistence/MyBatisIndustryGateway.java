package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.Industry;
import cn.merchant.admin.domain.gateway.IndustryGateway;
import cn.merchant.admin.infrastructure.persistence.mapper.IndustryMapper;
import cn.merchant.common.domain.BusinessException;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisIndustryGateway implements IndustryGateway {
    private final IndustryMapper mapper;

    public MyBatisIndustryGateway(IndustryMapper mapper) { this.mapper = mapper; }

    private static Industry toIndustry(IndustryMapper.Row row) {
        var people = Arrays.stream(row.staff().split(",")).map(String::trim).filter(id -> !id.isEmpty()).toList();
        var refs = new Industry.References(row.claimSequence(), row.channel(), row.promotion(), row.override());
        return new Industry(row.code(), row.name(), row.pitch(), row.welcomeText(), row.welcomeImage(), people,
                row.groupId(), row.enabled(), row.version(), row.staffCount() == null ? people.size() : row.staffCount(),
                refs.lockReason(row.staff(), row.pitch(), row.groupId(), row.welcomeText(), row.welcomeImage()), row.groupDismissed());
    }

    public boolean supportsDeletion() { return mapper.tables().contains("mc_industry_deleted"); }

    private List<Industry> select(String code) {
        var tables = mapper.tables();
        boolean split = tables.containsAll(List.of("mc_promotion","mc_promotion_staff","mc_channel_promotion"));
        return mapper.select(code, tables.contains("mc_industry_deleted"), tables.contains("mc_promotion"),
                        tables.contains("mc_welcome_override"), split)
                .stream().map(MyBatisIndustryGateway::toIndustry).toList();
    }

    public List<Industry> visible() { return select(null); }

    public Optional<Industry> find(String code) {
        return code == null ? Optional.empty() : select(code).stream().findFirst();
    }

    public Optional<Industry> lock(String code) {
        var row = mapper.lock(code);
        if (row == null || (supportsDeletion() && mapper.lockDeletion(row.code()) != null)) return Optional.empty();
        return Optional.of(toIndustry(row));
    }

    public List<Industry> lockVisible() {
        return mapper.lockVisible(supportsDeletion()).stream().map(MyBatisIndustryGateway::toIndustry).toList();
    }

    private static BusinessException duplicateCode() {
        return new BusinessException(409, "行业编码已使用（含已删除行业），请更换编码");
    }

    public void create(String code, Industry.Settings fields) {
        try {
            mapper.create(code, fields.name(), fields.pitch(), fields.staff(), fields.enabled());
        } catch (DuplicateKeyException duplicate) {
            throw new BusinessException(409, "生成的行业编码已被使用，请重新保存。");
        }
    }

    public void rename(String code, String replacement) {
        try {
            mapper.rename(code, replacement);
        } catch (DuplicateKeyException duplicate) {
            throw duplicateCode();
        } catch (DataIntegrityViolationException referenced) {
            throw new BusinessException(409, "行业编码已被其他业务引用，无法修改。");
        }
    }

    public void updateMetadata(String code, String name, boolean enabled) { mapper.updateMetadata(code, name, enabled); }

    public boolean update(String code, Industry.Settings fields, int version) {
        return mapper.update(code, fields.name(), fields.pitch(), fields.staff(), fields.enabled(), version) > 0;
    }

    public void setDefaults(String code, Industry.WelcomeDefaults defaults, int version) {
        mapper.setDefaults(code, defaults.text(), defaults.group(), defaults.image(), version);
    }

    public void project(String code, String pitch, List<String> people) {
        mapper.project(code, pitch, String.join(",", people));
    }

    public void markDeleted(String code) { mapper.markDeleted(code); }

    public void bumpVersion(String code) { mapper.bumpVersion(code); }
}
