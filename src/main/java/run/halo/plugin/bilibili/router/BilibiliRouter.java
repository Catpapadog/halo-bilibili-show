package run.halo.plugin.bilibili.router;

import static org.springframework.web.reactive.function.server.RequestPredicates.GET;
import static org.springframework.web.reactive.function.server.RouterFunctions.route;

import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import run.halo.app.theme.TemplateNameResolver;
import run.halo.app.theme.router.ModelConst;
import run.halo.plugin.bilibili.service.BilibiliService;

@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class BilibiliRouter {

    private final TemplateNameResolver templateNameResolver;
    private final BilibiliService bilibiliService;

    @Bean
    RouterFunction<ServerResponse> bilibiliPageRouter() {
        return route(GET("/bilibili").or(GET("/bilibili/")), this::renderBilibiliPage);
    }

    private Mono<ServerResponse> renderBilibiliPage(ServerRequest request) {
        return Mono.zip(
            bilibiliService.getProperties(),
            bilibiliService.getRecommendUps(),
            bilibiliService.getFolders()
        ).flatMap(tuple -> {
            var props = tuple.getT1();
            var recommendUps = tuple.getT2();
            var folders = tuple.getT3();

            Map<String, Object> model = new HashMap<>();
            model.put("title", props.getPageTitle());
            model.put("recommendTitle", props.getRecommendTitle());
            model.put("favSectionTitle", props.getFavSectionTitle());
            model.put("pageSize", props.getPageSize());
            model.put("recommendUps", recommendUps);
            model.put("folders", folders);
            model.put("hasUid", !props.getUid().isEmpty());
            model.put("hasUpstreamError", StringUtils.hasText(bilibiliService.getLastErrorMessage()));
            model.put(ModelConst.TEMPLATE_ID, "plugin:plugin-bilibili:bilibili");

            return templateNameResolver.resolveTemplateNameOrDefault(request.exchange(), "bilibili")
                .flatMap(templateName -> ServerResponse.ok().render(templateName, model));
        });
    }
}
