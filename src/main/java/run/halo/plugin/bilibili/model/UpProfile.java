package run.halo.plugin.bilibili.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpProfile {
    private Long mid;
    private String name;
    private String face;
    private String sign;
    private Long fans;
    private String fansFormatted;
    private Integer level;
    private String spaceUrl;
}
