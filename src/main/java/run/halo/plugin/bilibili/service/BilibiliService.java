package run.halo.plugin.bilibili.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import io.netty.channel.ChannelOption;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import run.halo.app.plugin.ReactiveSettingFetcher;
import run.halo.plugin.bilibili.config.BilibiliProperties;
import run.halo.plugin.bilibili.model.FavFolder;
import run.halo.plugin.bilibili.model.FavPageResult;
import run.halo.plugin.bilibili.model.FavVideo;
import run.halo.plugin.bilibili.model.UpProfile;

@Slf4j
@Service
@RequiredArgsConstructor
public class BilibiliService {

    private static final String USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String REFERER = "https://www.bilibili.com/";
    private static final String ORIGIN = "https://www.bilibili.com";
    private static final int MAX_BUFFER_BYTES = 4 * 1024 * 1024;
    private static final int MAX_CACHE_ENTRIES = 200;
    private static final int MAX_PAGE_NUMBER = 100;
    private static final int MAX_RECOMMEND_UPS = 30;
    private static final long BUVID_TTL_MS = 12 * 3600_000L;

    private static final DateTimeFormatter DATE_FORMATTER =
        DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ReactiveSettingFetcher settingFetcher;

    private final WebClient webClient = WebClient.builder()
        .baseUrl("https://api.bilibili.com")
        .clientConnector(new ReactorClientHttpConnector(
            HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 5000)
                .responseTimeout(Duration.ofSeconds(10))
        ))
        .exchangeStrategies(ExchangeStrategies.builder()
            .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(MAX_BUFFER_BYTES))
            .build())
        .defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT)
        .defaultHeader(HttpHeaders.REFERER, REFERER)
        .defaultHeader(HttpHeaders.ORIGIN, ORIGIN)
        .build();

    private final Map<String, CacheEntry<?>> cache = Collections.synchronizedMap(
        new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, CacheEntry<?>> eldest) {
                return size() > MAX_CACHE_ENTRIES;
            }
        }
    );

    private final ConcurrentHashMap<String, Mono<?>> inFlight = new ConcurrentHashMap<>();
    private final AtomicReference<BuvidCookie> buvidRef = new AtomicReference<>();
    private final AtomicReference<String> lastErrorMessage = new AtomicReference<>("");

    private record CacheEntry<T>(T data, long expireAt) {
        boolean isExpired() {
            return System.currentTimeMillis() > expireAt;
        }
    }

    private record BuvidCookie(String buvid3, String buvid4, long expireAt) {
        boolean isExpired() {
            return System.currentTimeMillis() > expireAt;
        }

        String toCookieHeader() {
            StringBuilder sb = new StringBuilder();
            if (StringUtils.hasText(buvid3)) {
                sb.append("buvid3=").append(buvid3).append("; ");
            }
            if (StringUtils.hasText(buvid4)) {
                sb.append("buvid4=").append(buvid4).append("; ");
            }
            sb.append("b_nut=").append(Instant.now().getEpochSecond());
            return sb.toString();
        }
    }

    public String getLastErrorMessage() {
        return lastErrorMessage.get();
    }

    private Mono<JsonNode> parseJson(String raw) {
        try {
            return Mono.just(objectMapper.readTree(raw));
        } catch (Exception e) {
            return Mono.error(new IllegalStateException("JSON 解析失败: " + e.getMessage(), e));
        }
    }

    public Mono<BilibiliProperties> getProperties() {
        Mono<JsonNode> basicMono = settingFetcher.get("basic").defaultIfEmpty(MissingNode.getInstance());
        Mono<JsonNode> recommendMono = settingFetcher.get("recommend").defaultIfEmpty(MissingNode.getInstance());
        Mono<JsonNode> displayMono = settingFetcher.get("display").defaultIfEmpty(MissingNode.getInstance());

        return Mono.zip(basicMono, recommendMono, displayMono).map(tuple -> {
            JsonNode basic = tuple.getT1();
            JsonNode recommend = tuple.getT2();
            JsonNode display = tuple.getT3();
            BilibiliProperties props = new BilibiliProperties();
            if (basic != null && !basic.isMissingNode()) {
                props.setUid(basic.path("uid").asText("").trim());
                props.setSessdata(basic.path("sessdata").asText("").trim());
                props.setIncludeMediaIds(basic.path("includeMediaIds").asText("").trim());
                props.setExcludeMediaIds(basic.path("excludeMediaIds").asText("").trim());
            }
            if (recommend != null && !recommend.isMissingNode()) {
                String recTitle = recommend.path("recommendTitle").asText("推荐 UP 主");
                props.setRecommendTitle(StringUtils.hasText(recTitle) ? recTitle : "推荐 UP 主");
                props.setRecommendUpMids(recommend.path("recommendUpMids").asText("").trim());
            }
            if (display != null && !display.isMissingNode()) {
                String title = display.path("pageTitle").asText("B站收藏与推荐");
                props.setPageTitle(StringUtils.hasText(title) ? title : "B站收藏与推荐");
                String favTitle = display.path("favSectionTitle").asText("我的收藏夹");
                props.setFavSectionTitle(StringUtils.hasText(favTitle) ? favTitle : "我的收藏夹");
                int pageSize = display.path("pageSize").asInt(20);
                props.setPageSize(Math.max(1, Math.min(40, pageSize)));
                props.setHideInvalid(display.path("hideInvalid").asBoolean(true));
                props.setOptimizeCover(display.path("optimizeCover").asBoolean(true));
                int cacheMin = display.path("cacheMinutes").asInt(30);
                props.setCacheMinutes(Math.max(5, Math.min(1440, cacheMin)));
            }
            return props;
        });
    }

    public void clearCache() {
        cache.clear();
        inFlight.clear();
        buvidRef.set(null);
        lastErrorMessage.set("");
        log.info("Bilibili favorite & UP cache cleared.");
    }

    private Mono<String> resolveCookieHeader(BilibiliProperties props) {
        BuvidCookie current = buvidRef.get();
        Mono<BuvidCookie> buvidMono;
        if (current != null && !current.isExpired()) {
            buvidMono = Mono.just(current);
        } else {
            buvidMono = webClient.get()
                .uri("/x/frontend/finger/spi")
                .retrieve()
                .bodyToMono(String.class)
                .flatMap(this::parseJson)
                .map(root -> {
                    JsonNode data = root.path("data");
                    String b3 = data.path("b_3").asText("");
                    String b4 = data.path("b_4").asText("");
                    BuvidCookie fresh = new BuvidCookie(b3, b4, System.currentTimeMillis() + BUVID_TTL_MS);
                    buvidRef.set(fresh);
                    return fresh;
                })
                .onErrorResume(err -> {
                    log.debug("Failed to fetch Bilibili spi buvid: {}", err.getMessage());
                    return Mono.just(new BuvidCookie("", "", System.currentTimeMillis() + 60_000L));
                });
        }

        return buvidMono.map(buvid -> {
            String base = buvid.toCookieHeader();
            if (StringUtils.hasText(props.getSessdata())) {
                return base + "; SESSDATA=" + props.getSessdata();
            }
            return base;
        });
    }

    @SuppressWarnings("unchecked")
    private <T> Mono<T> getOrLoadCached(String cacheKey, long ttlMs, Supplier<Mono<T>> loader, T emptyFallback) {
        CacheEntry<T> cached = (CacheEntry<T>) cache.get(cacheKey);
        if (cached != null && !cached.isExpired()) {
            return Mono.just(cached.data());
        }

        return (Mono<T>) inFlight.computeIfAbsent(cacheKey, key ->
            loader.get()
                .doOnNext(data -> {
                    lastErrorMessage.set("");
                    cache.put(key, new CacheEntry<>(data, System.currentTimeMillis() + ttlMs));
                })
                .onErrorResume(err -> {
                    String readable = formatUpstreamError(err);
                    lastErrorMessage.set(readable);
                    log.warn("Bilibili upstream fetch failed for key [{}]: {}", key, readable);
                    if (cached != null) {
                        return Mono.just(cached.data());
                    }
                    return Mono.just(emptyFallback);
                })
                .doFinally(signal -> inFlight.remove(key))
                .cache()
        );
    }

    private String formatUpstreamError(Throwable err) {
        if (err instanceof WebClientResponseException wcre) {
            return "HTTP " + wcre.getStatusCode().value() + " (" + wcre.getStatusText() + ")";
        }
        return err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName();
    }

    public Mono<List<UpProfile>> getRecommendUps() {
        return getProperties().flatMap(props -> {
            Set<Long> mids = props.parsedRecommendUpMids();
            if (mids.isEmpty()) {
                return Mono.just(Collections.emptyList());
            }
            String cacheKey = String.join(":",
                "recommendUps",
                props.getRecommendUpMids(),
                String.valueOf(props.isOptimizeCover())
            );
            long ttlMs = props.getCacheMinutes() * 60_000L;
            return getOrLoadCached(cacheKey, ttlMs, () -> fetchRecommendUpsRemote(props, mids), Collections.emptyList());
        });
    }

    private Mono<List<UpProfile>> fetchRecommendUpsRemote(BilibiliProperties props, Set<Long> mids) {
        return resolveCookieHeader(props).flatMap(cookieHeader ->
            Flux.fromIterable(mids)
                .filter(mid -> mid != null && mid > 0)
                .take(MAX_RECOMMEND_UPS)
                .concatMap(mid -> fetchSingleUpCard(cookieHeader, props, mid))
                .collectList()
        );
    }

    private Mono<UpProfile> fetchSingleUpCard(String cookieHeader, BilibiliProperties props, long mid) {
        return webClient.get()
            .uri(uriBuilder -> uriBuilder
                .path("/x/web-interface/card")
                .queryParam("mid", mid)
                .build())
            .header(HttpHeaders.COOKIE, cookieHeader)
            .retrieve()
            .bodyToMono(String.class)
            .flatMap(this::parseJson)
            .flatMap(root -> {
                if (root.path("code").asInt(-1) != 0) {
                    log.warn("Failed to fetch UP card for mid {}: {}", mid, root.path("message").asText());
                    return Mono.empty();
                }
                JsonNode data = root.path("data");
                JsonNode card = data.path("card");
                if (card.isMissingNode() || card.isNull()) {
                    return Mono.empty();
                }
                long fans = card.path("fans").asLong(data.path("follower").asLong(0));
                int level = card.path("level_info").path("current_level").asInt(0);
                return Mono.just(UpProfile.builder()
                    .mid(mid)
                    .name(card.path("name").asText("UP_" + mid))
                    .face(formatAvatarUrl(card.path("face").asText(""), props.isOptimizeCover()))
                    .sign(card.path("sign").asText(""))
                    .fans(fans)
                    .fansFormatted(formatCount(fans))
                    .level(level)
                    .spaceUrl("https://space.bilibili.com/" + mid)
                    .build());
            })
            .onErrorResume(err -> {
                log.warn("Error fetching UP card for mid {}: {}", mid, err.getMessage());
                return Mono.empty();
            });
    }

    public Mono<List<FavFolder>> getFolders() {
        return getProperties().flatMap(props -> {
            if (!StringUtils.hasText(props.getUid())) {
                return Mono.just(Collections.emptyList());
            }
            String cacheKey = String.join(":",
                "folders",
                props.getUid(),
                props.sessdataFingerprint(),
                props.getIncludeMediaIds(),
                props.getExcludeMediaIds()
            );
            long ttlMs = props.getCacheMinutes() * 60_000L;
            return getOrLoadCached(cacheKey, ttlMs, () -> fetchFoldersRemote(props), Collections.emptyList());
        });
    }

    public Mono<FavPageResult> getVideos(Long mediaId, Integer pageParam, Integer sizeParam) {
        return Mono.zip(getProperties(), getFolders()).flatMap(tuple -> {
            BilibiliProperties props = tuple.getT1();
            List<FavFolder> allowedFolders = tuple.getT2();

            int page = (pageParam == null || pageParam < 1) ? 1 : Math.min(MAX_PAGE_NUMBER, pageParam);
            int size = (sizeParam == null || sizeParam < 1) ? props.getPageSize() : Math.min(40, sizeParam);

            if (allowedFolders.isEmpty()) {
                return Mono.just(emptyPageResult(page, size));
            }

            long targetId;
            if (mediaId != null && mediaId > 0) {
                boolean allowed = allowedFolders.stream()
                    .anyMatch(f -> mediaId.equals(f.getMediaId()) || mediaId.equals(f.getFid()));
                if (!allowed) {
                    return Mono.error(new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Requested mediaId is not in the allowed folder list."
                    ));
                }
                targetId = allowedFolders.stream()
                    .filter(f -> mediaId.equals(f.getMediaId()) || mediaId.equals(f.getFid()))
                    .map(FavFolder::getMediaId)
                    .findFirst()
                    .orElse(mediaId);
            } else {
                targetId = allowedFolders.get(0).getMediaId();
            }

            String cacheKey = String.join(":",
                "videos",
                props.getUid(),
                props.sessdataFingerprint(),
                String.valueOf(targetId),
                String.valueOf(page),
                String.valueOf(size),
                String.valueOf(props.isHideInvalid()),
                String.valueOf(props.isOptimizeCover())
            );
            long ttlMs = props.getCacheMinutes() * 60_000L;
            return getOrLoadCached(
                cacheKey,
                ttlMs,
                () -> fetchVideosRemote(props, targetId, page, size),
                emptyPageResult(page, size)
            );
        });
    }

    private FavPageResult emptyPageResult(int page, int size) {
        return FavPageResult.builder()
            .page(page)
            .size(size)
            .total(0)
            .hasMore(false)
            .items(Collections.emptyList())
            .build();
    }

    private Mono<List<FavFolder>> fetchFoldersRemote(BilibiliProperties props) {
        return resolveCookieHeader(props).flatMap(cookieHeader ->
            webClient.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/x/v3/fav/folder/created/list-all")
                    .queryParam("up_mid", props.getUid())
                    .build())
                .header(HttpHeaders.COOKIE, cookieHeader)
                .retrieve()
                .bodyToMono(String.class)
                .flatMap(this::parseJson)
                .flatMap(root -> {
                    int code = root.path("code").asInt(-1);
                    if (code != 0) {
                        return Mono.error(new IllegalStateException(
                            "B站接口返回错误 (code=" + code + "): " + root.path("message").asText()
                        ));
                    }
                    JsonNode listNode = root.path("data").path("list");
                    Set<Long> includeIds = props.parsedIncludeIds();
                    Set<Long> excludeIds = props.parsedExcludeIds();
                    List<FavFolder> folders = new ArrayList<>();

                    if (listNode.isArray()) {
                        for (JsonNode item : listNode) {
                            long id = item.path("id").asLong();
                            long fid = item.path("fid").asLong();
                            if (!includeIds.isEmpty() && !includeIds.contains(id) && !includeIds.contains(fid)) {
                                continue;
                            }
                            if (excludeIds.contains(id) || excludeIds.contains(fid)) {
                                continue;
                            }
                            folders.add(FavFolder.builder()
                                .mediaId(id)
                                .fid(fid)
                                .title(item.path("title").asText("默认收藏夹"))
                                .cover(formatCoverUrl(item.path("cover").asText(""), props.isOptimizeCover()))
                                .intro(item.path("intro").asText(""))
                                .mediaCount(item.path("media_count").asInt(0))
                                .build());
                        }
                    }

                    if (folders.isEmpty() && !includeIds.isEmpty()) {
                        return Flux.fromIterable(includeIds)
                            .filter(id -> !excludeIds.contains(id))
                            .concatMap(id -> fetchSingleFolderMeta(cookieHeader, props, id))
                            .collectList();
                    }

                    return Mono.just(folders);
                })
        );
    }

    private Mono<FavFolder> fetchSingleFolderMeta(String cookieHeader, BilibiliProperties props, long mediaId) {
        return webClient.get()
            .uri(uriBuilder -> uriBuilder
                .path("/x/v3/fav/resource/list")
                .queryParam("media_id", mediaId)
                .queryParam("pn", 1)
                .queryParam("ps", 1)
                .queryParam("platform", "web")
                .build())
            .header(HttpHeaders.COOKIE, cookieHeader)
            .retrieve()
            .bodyToMono(String.class)
            .flatMap(this::parseJson)
            .flatMap(root -> {
                if (root.path("code").asInt(-1) != 0) {
                    return Mono.empty();
                }
                JsonNode info = root.path("data").path("info");
                if (info.isMissingNode() || info.isNull()) {
                    return Mono.empty();
                }
                return Mono.just(FavFolder.builder()
                    .mediaId(info.path("id").asLong(mediaId))
                    .fid(info.path("fid").asLong())
                    .title(info.path("title").asText("收藏夹 " + mediaId))
                    .cover(formatCoverUrl(info.path("cover").asText(""), props.isOptimizeCover()))
                    .intro(info.path("intro").asText(""))
                    .mediaCount(info.path("media_count").asInt(0))
                    .build());
            })
            .onErrorResume(err -> Mono.empty());
    }

    private Mono<FavPageResult> fetchVideosRemote(BilibiliProperties props, long mediaId, int page, int size) {
        return resolveCookieHeader(props).flatMap(cookieHeader ->
            webClient.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/x/v3/fav/resource/list")
                    .queryParam("media_id", mediaId)
                    .queryParam("pn", page)
                    .queryParam("ps", size)
                    .queryParam("platform", "web")
                    .build())
                .header(HttpHeaders.COOKIE, cookieHeader)
                .retrieve()
                .bodyToMono(String.class)
                .flatMap(this::parseJson)
                .map(root -> {
                    int code = root.path("code").asInt(-1);
                    if (code != 0) {
                        throw new IllegalStateException(
                            "B站接口返回错误 (code=" + code + "): " + root.path("message").asText()
                        );
                    }
                    JsonNode data = root.path("data");
                    JsonNode info = data.path("info");
                    FavFolder folder = FavFolder.builder()
                        .mediaId(info.path("id").asLong(mediaId))
                        .fid(info.path("fid").asLong())
                        .title(info.path("title").asText(""))
                        .cover(formatCoverUrl(info.path("cover").asText(""), props.isOptimizeCover()))
                        .intro(info.path("intro").asText(""))
                        .mediaCount(info.path("media_count").asInt(0))
                        .build();

                    JsonNode medias = data.path("medias");
                    List<FavVideo> videos = new ArrayList<>();
                    if (medias.isArray()) {
                        for (JsonNode m : medias) {
                            int attr = m.path("attr").asInt(0);
                            int type = m.path("type").asInt(2);
                            String title = m.path("title").asText("");
                            boolean isInvalid = (attr == 9) || "已失效视频".equals(title);
                            if (isInvalid && props.isHideInvalid()) {
                                continue;
                            }

                            long id = m.path("id").asLong();
                            String bvid = m.path("bvid").asText("");
                            int durationSec = m.path("duration").asInt(0);
                            long favTime = m.path("fav_time").asLong(0);
                            JsonNode upper = m.path("upper");
                            JsonNode cntInfo = m.path("cnt_info");

                            String resolvedLink = resolveMediaLink(m, type, id, bvid, isInvalid);

                            videos.add(FavVideo.builder()
                                .id(id)
                                .type(type)
                                .bvid(bvid)
                                .title(title)
                                .cover(formatCoverUrl(m.path("cover").asText(""), props.isOptimizeCover()))
                                .intro(m.path("intro").asText(""))
                                .duration(durationSec)
                                .durationFormatted(formatDuration(durationSec))
                                .upperName(upper.path("name").asText("未知UP主"))
                                .upperMid(upper.path("mid").asLong(0))
                                .upperFace(formatAvatarUrl(upper.path("face").asText(""), props.isOptimizeCover()))
                                .playCountFormatted(formatCount(cntInfo.path("play").asLong(0)))
                                .danmakuCountFormatted(formatCount(cntInfo.path("danmaku").asLong(0)))
                                .favTime(favTime)
                                .favTimeFormatted(favTime > 0 ? DATE_FORMATTER.format(Instant.ofEpochSecond(favTime)) : "")
                                .invalid(isInvalid)
                                .link(resolvedLink)
                                .build());
                        }
                    }

                    return FavPageResult.builder()
                        .folder(folder)
                        .page(page)
                        .size(size)
                        .total(folder.getMediaCount())
                        .hasMore(data.path("has_more").asBoolean(false))
                        .items(videos)
                        .build();
                })
        );
    }

    private String resolveMediaLink(JsonNode item, int type, long id, String bvid, boolean isInvalid) {
        if (isInvalid) {
            return "";
        }
        if (StringUtils.hasText(bvid)) {
            return "https://www.bilibili.com/video/" + bvid;
        }
        if (type == 24) {
            long seasonId = item.path("ogv").path("season_id").asLong(0);
            if (seasonId > 0) {
                return "https://www.bilibili.com/bangumi/play/ss" + seasonId;
            }
            if (id > 0) {
                return "https://www.bilibili.com/bangumi/play/ep" + id;
            }
        }
        if (type == 12 && id > 0) {
            return "https://www.bilibili.com/audio/au" + id;
        }
        String rawLink = item.path("link").asText("");
        if (rawLink.startsWith("https://www.bilibili.com/")) {
            return rawLink;
        }
        return "";
    }

    private String formatCoverUrl(String url, boolean optimizeCover) {
        String normalized = normalizeHttps(url);
        if (!StringUtils.hasText(normalized)) {
            return "";
        }
        if (optimizeCover && normalized.contains("hdslb.com") && !normalized.contains("@")) {
            return normalized + "@672w_378h_1c.webp";
        }
        return normalized;
    }

    private String formatAvatarUrl(String url, boolean optimizeCover) {
        String normalized = normalizeHttps(url);
        if (!StringUtils.hasText(normalized)) {
            return "";
        }
        if (optimizeCover && normalized.contains("hdslb.com") && !normalized.contains("@")) {
            return normalized + "@160w_160h_1c.webp";
        }
        return normalized;
    }

    private String normalizeHttps(String url) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        if (url.startsWith("//")) {
            return "https:" + url;
        }
        if (url.startsWith("http://")) {
            return "https://" + url.substring(7);
        }
        return url;
    }

    private String formatDuration(int totalSeconds) {
        if (totalSeconds <= 0) {
            return "00:00";
        }
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%02d:%02d", minutes, seconds);
    }

    private String formatCount(long count) {
        if (count >= 100_000_000L) {
            return String.format("%.1f亿", count / 100_000_000.0);
        }
        if (count >= 10_000L) {
            return String.format("%.1f万", count / 10_000.0);
        }
        return String.valueOf(count);
    }
}
