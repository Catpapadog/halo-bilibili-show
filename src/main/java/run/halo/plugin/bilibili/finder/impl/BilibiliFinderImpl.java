package run.halo.plugin.bilibili.finder.impl;

import java.util.Collections;
import java.util.List;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;
import run.halo.app.theme.finders.Finder;
import run.halo.plugin.bilibili.finder.BilibiliFinder;
import run.halo.plugin.bilibili.model.FavFolder;
import run.halo.plugin.bilibili.model.FavPageResult;
import run.halo.plugin.bilibili.model.UpProfile;
import run.halo.plugin.bilibili.service.BilibiliService;

@Finder("bilibiliFinder")
@RequiredArgsConstructor
public class BilibiliFinderImpl implements BilibiliFinder {

    private final BilibiliService bilibiliService;

    @Override
    public Mono<List<UpProfile>> getRecommendUps() {
        return bilibiliService.getRecommendUps();
    }

    @Override
    public Mono<List<FavFolder>> getFolders() {
        return bilibiliService.getFolders();
    }

    @Override
    public Mono<FavPageResult> getVideos(Long mediaId, Integer page, Integer size) {
        int safePage = (page == null || page < 1) ? 1 : page;
        int safeSize = (size == null || size < 1) ? 20 : size;
        return bilibiliService.getVideos(mediaId, safePage, safeSize)
            .onErrorReturn(FavPageResult.builder()
                .page(safePage)
                .size(safeSize)
                .total(0)
                .hasMore(false)
                .items(Collections.emptyList())
                .build());
    }
}
