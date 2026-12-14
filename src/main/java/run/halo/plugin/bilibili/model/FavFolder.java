package run.halo.plugin.bilibili.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FavFolder {
    private Long mediaId;
    private Long fid;
    private String title;
    private String cover;
    private String intro;
    private Integer mediaCount;
}
