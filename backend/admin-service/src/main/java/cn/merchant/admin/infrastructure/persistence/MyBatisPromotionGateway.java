package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.Promotion;
import cn.merchant.admin.domain.gateway.PromotionGateway;
import cn.merchant.admin.infrastructure.persistence.mapper.PromotionMapper;
import cn.merchant.admin.infrastructure.persistence.mapper.PromotionMapper.Row;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import static java.nio.charset.StandardCharsets.UTF_8;

@Repository
public class MyBatisPromotionGateway implements PromotionGateway {
    private final PromotionMapper mapper;

    public MyBatisPromotionGateway(PromotionMapper mapper) { this.mapper = mapper; }

    public boolean installed() { return mapper.tableCount() == 3; }

    public List<String> staff(String code) {
        return mapper.staff(code).stream().map(id -> new String(id, UTF_8)).toList();
    }

    private List<Promotion> select(Long id) {
        var groups = mapper.select(id).stream().collect(Collectors.groupingBy(Row::id, LinkedHashMap::new, Collectors.toList()));
        return groups.values().stream().map(rows -> {
            Row row = rows.getFirst();
            var people = rows.stream().map(Row::member).filter(Objects::nonNull).map(b -> new String(b, UTF_8)).toList();
            var names = rows.stream().filter(r -> r.name() != null)
                    .collect(Collectors.toMap(r -> new String(r.member(), UTF_8), Row::name));
            return new Promotion(Long.toString(row.id()), Promotion.displayCode(row.id()), row.industryCode(), people,
                    row.pitch(), row.friends(), row.defaultFor() != null, row.version(), names);
        }).toList();
    }

    public List<Promotion> list() { return select(null); }

    public Optional<Promotion> find(long id) { return select(id).stream().findFirst(); }

    public Long lockDefault(String code) { return mapper.lockDefault(code); }

    public long create(String code, String pitch, List<String> people, boolean first) {
        var row = new PromotionMapper.Insert(code, pitch, first ? code : null);
        mapper.create(row);
        addStaff(row.id, people);
        return row.id;
    }

    public void update(long id, String pitch, List<String> people) {
        mapper.update(id, pitch);
        mapper.deleteStaff(id);
        addStaff(id, people);
    }

    private void addStaff(long id, List<String> people) {
        List<PromotionMapper.Member> members = new ArrayList<>();
        for (var person : people) members.add(new PromotionMapper.Member(person.getBytes(UTF_8), members.size()+1));
        mapper.addStaff(id, members);
    }

    public void changeDefault(String code, long id) {
        mapper.unsetDefault(code);
        mapper.setDefault(id);
    }

    public boolean hasAlternatives(String code, long id) { return mapper.countOthers(code, id) > 0; }

    public void markDeleted(long id) { mapper.markDeleted(id); }
}
