package run.halo.plugin.bilibili.finder;

import java.util.List;
import reactor.core.publisher.Mono;
import run.halo.plugin.bilibili.model.FavFolder;
import run.halo.plugin.bilibili.model.FavPageResult;
import run.halo.plugin.bilibili.model.UpProfile;

public interface BilibiliFinder {

    Mono<List<UpProfile>> getRecommendUps();

    Mono<List<FavFolder>> getFolders();

    Mono<FavPageResult> getVideos(Long mediaId, Integer page, Integer size);
}
