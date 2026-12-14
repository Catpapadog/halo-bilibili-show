# halo-plugin-bilibili (v1.0.6)

在 Halo 2.x 博客中安全展示哔哩哔哩 **推荐 UP 主 + 收藏夹视频列表**（上下双区块布局）的自用插件。

## v1.0.6 修复
- **修复未登录访客 / 外网访问接口 403 问题**：在 `roleTemplates.yaml` 中新增 `role-template-bilibili-anonymous` 角色模板并声明 `rbac.authorization.halo.run/aggregate-to-anonymous: "true"`，授权未登录访客只读访问 `/apis/api.bilibili.halo.run/v1alpha1/{ups,folders,videos}`（管理员接口 `console.api.*` 仍保持严格受限）。
- **保持默认地址栏干净**：进入 `/bilibili` 浏览默认第一个收藏夹时不再追加 `?mediaId=...` 参数。
