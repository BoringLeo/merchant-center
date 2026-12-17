package cn.merchant.promoter.application;

import cn.merchant.promoter.domain.ClaimContext.Configuration;
import cn.merchant.promoter.domain.Industry;
import cn.merchant.promoter.domain.Problem;
import cn.merchant.promoter.domain.Welcome;
import cn.merchant.promoter.domain.gateway.IndustryGateway;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IndustryService {
    public record Listing(String code, String name, String pitch, int version) {
        private static Listing from(Industry item) {
            return new Listing(item.code(), item.name(), item.pitch(), item.version());
        }
    }

    private final IndustryGateway industries;
    private final Set<String> pilot;

    public IndustryService(IndustryGateway industries, @Value("${PROMOTER_PILOT_INDUSTRIES:}") String pilotCodes) {
        this.industries = industries;
        this.pilot = pilotCodes.isBlank() ? Set.of() : Arrays.stream(pilotCodes.split(",", -1))
                .map(String::trim)
                .map(code -> {
                    if (!code.matches("[a-zA-Z0-9_-]{1,32}"))
                        throw new IllegalArgumentException("PROMOTER_PILOT_INDUSTRIES contains an invalid industry code");
                    return code.toUpperCase(Locale.ROOT);
                }).collect(Collectors.toUnmodifiableSet());
    }

    private boolean visible(String code) {
        return pilot.isEmpty() || pilot.contains(code.toUpperCase(Locale.ROOT));
    }

    void requireVisible(String code) {
        if (!visible(code)) throw Industry.unavailable();
    }

    public record Plan(Industry industry, List<Welcome.Staff> snapshots) {}

    // A concurrent edit must not put new welcome rules on an older version.
    // This read-only snapshot ends before reservation or any WeCom I/O.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Plan plan(Configuration config) {
        var industry = industries.find(config.code()).orElseThrow(Industry::unavailable);
        industry.requireClaimable(config.version());
        var staff = industries.activeStaff(industry);
        if (!config.staff().equals(staff.stream().map(Welcome.Staff::id).toList()))
            throw new Problem(409, "可接待客服已更新，请重新领码。", "CLAIM_EXPIRED");
        return new Plan(industry, staff);
    }

    public List<Listing> list() {
        return industries.list().stream().filter(Industry::available).filter(i -> visible(i.code()))
                .map(Listing::from).toList();
    }

    public Listing find(String code) {
        requireVisible(code);
        return industries.find(code).filter(Industry::available).map(Listing::from).orElseThrow(Industry::unavailable);
    }
}
