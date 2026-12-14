package run.halo.plugin.bilibili.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FavVideo {
    private Long id;
    private Integer type;
    private String bvid;
    private String title;
    private String cover;
    private String intro;
    private Integer duration;
    private String durationFormatted;
    private String upperName;
    private Long upperMid;
    private String upperFace;
    private String playCountFormatted;
    private String danmakuCountFormatted;
    private Long favTime;
    private String favTimeFormatted;
    private boolean invalid;
    private String link;
}
