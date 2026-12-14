package run.halo.plugin.bilibili.model;

import java.util.Collections;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FavPageResult {
    private FavFolder folder;
    private int page;
    private int size;
    private int total;
    private boolean hasMore;
    @Builder.Default
    private List<FavVideo> items = Collections.emptyList();
}
