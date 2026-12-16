package cn.merchant.promoter.domain;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public record Channel(String key, String industryCode, List<String> staffIds, String groupId,
                      int version, String status, String configId) {
    public static final String CREATING = "CREATING";
    public static final String READY = "READY";
    public static final String RETRY = "RETRY";
    public static final String UNKNOWN = "UNKNOWN";

    public static void requireStaffLimit(int count) {
        if (count > 100) throw new Problem(409, "一个企微联系我二维码最多可绑定 100 名客服，请联系运营调整推广配置。");
    }

    public Channel {
        staffIds = List.copyOf(staffIds);
        if (staffIds.isEmpty() || staffIds.stream().anyMatch(String::isBlank)
                || staffIds.size() != Set.copyOf(staffIds).size()) throw changed();
    }

    // Only a single-member code identifies its recipient before WeCom sends the callback.
    public String staffId() {
        return staffIds.size() == 1 ? staffIds.get(0) : "";
    }

    public static Channel reserve(String code, List<String> staffIds, Industry industry) {
        // WeCom's state is limited in size and must not expose a promoter identity.
        String key = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        return new Channel(key, code, staffIds, industry.groupId(), industry.version(), CREATING, null);
    }

    public void requireRequest(String code, int currentVersion, List<String> active) {
        if (!industryCode.equals(code)) throw new Problem(409, "领取凭据与行业不匹配。");
        if (currentVersion != version || !Set.copyOf(staffIds).equals(Set.copyOf(active)))
            throw new Problem(409, "领码凭据已过期，请重新领码。", "CLAIM_EXPIRED");
    }

    public Channel resume() {
        return switch (status) {
            case READY -> {
                if (configId == null || configId.isBlank() || configId.equals("demo-" + key))
                    throw new Problem(409, "客服码缺少有效的企微配置编号，请联系运营核对。");
                yield this;
            }
            case RETRY -> {
                if (configId != null) throw new Problem(409, "已有关联的企微渠道，请联系运营核对。");
                yield new Channel(key, industryCode, staffIds, groupId, version, CREATING, null);
            }
            case UNKNOWN -> throw new Problem(409, "企微渠道状态待核对，请联系运营。");
            default -> throw new Problem(409, "渠道正在生成，请稍后重试本次领码。若持续未完成，请运营按签发渠道核对。");
        };
    }

    public String recoveryId(String supplied) {
        String candidate = supplied == null ? configId : supplied;
        if (candidate == null || candidate.isBlank())
            throw new Problem(409, "本地未记录企微配置编号，请核实后指定 merchant.remote-config-id。");
        if (configId != null && !candidate.equals(configId))
            throw new Problem(409, "该渠道已关联其他企微配置，已保留原状态。");
        if (READY.equals(status) && configId == null)
            throw new Problem(409, "本地可用渠道缺少配置编号，请人工核对。");
        if (!READY.equals(status) && !CREATING.equals(status) && !UNKNOWN.equals(status) && !RETRY.equals(status))
            throw changed();
        return candidate;
    }

    public static Problem changed() {
        return new Problem(409, "渠道状态已变化，请重新核对。");
    }
}
