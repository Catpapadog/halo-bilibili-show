package run.halo.plugin.bilibili.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Data;
import org.springframework.util.StringUtils;

@Data
public class BilibiliProperties {

    private String uid = "";
    private String sessdata = "";
    private String includeMediaIds = "";
    private String excludeMediaIds = "";

    private String recommendTitle = "推荐 UP 主";
    private String recommendUpMids = "";

    private String pageTitle = "B站收藏与推荐";
    private String favSectionTitle = "我的收藏夹";
    private int pageSize = 20;
    private boolean hideInvalid = true;
    private boolean optimizeCover = true;
    private int cacheMinutes = 30;

    public Set<Long> parsedIncludeIds() {
        return parseLongSet(includeMediaIds);
    }

    public Set<Long> parsedExcludeIds() {
        return parseLongSet(excludeMediaIds);
    }

    public Set<Long> parsedRecommendUpMids() {
        return parseLongSet(recommendUpMids);
    }

    public String sessdataFingerprint() {
        if (!StringUtils.hasText(sessdata)) {
            return "anon";
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sessdata.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 12);
        } catch (NoSuchAlgorithmException e) {
            return String.valueOf(sessdata.hashCode());
        }
    }

    private Set<Long> parseLongSet(String raw) {
        if (!StringUtils.hasText(raw)) {
            return Collections.emptySet();
        }
        return Arrays.stream(raw.split("[,，\s]+"))
            .map(String::trim)
            .filter(StringUtils::hasText)
            .map(val -> {
                try {
                    return Long.parseLong(val);
                } catch (NumberFormatException ignored) {
                    return null;
                }
            })
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
