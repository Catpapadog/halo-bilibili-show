# Bilibili 收藏夹与UP主展示（Halo 2.x 插件）

在 Halo 2.x 博客中安全、优雅地展示哔哩哔哩（Bilibili）**推荐 UP 主**与**收藏夹视频列表**的插件。采用上下双区块布局，自带独立展示页 `/bilibili`、主题模板 `Finder API` 与 `REST API`。

- **开源仓库**：[Catpapadog/halo-bilibili-show](https://github.com/Catpapadog/halo-bilibili-show)
- **问题反馈**：[GitHub Issues](https://github.com/Catpapadog/halo-bilibili-show/issues)
- **开发模式**：基于 AI Agent 辅助开发（Vibe Coding）构建，并已完成完整人工代码审查、安全自查与真机验证
- **适用版本**：`Halo >= 2.22.1`（基于 Halo `2.22.5` API & `JDK 21` 构建）
- **开源协议**：`GPL-3.0`

---

## 开发说明（AI Agent / Vibe Coding）

本项目基于 **AI Agent 协同开发（Vibe Coding）** 模式完成架构设计与迭代演进，并严格按照 Halo 插件生态规范与《Halo 应用市场审核指南》完成了全链路人工验证：

- **代码审查与生态适配**：针对 Halo 2.22+ 响应式 WebFlux 架构、PF4J 插件类加载器隔离、RBAC 角色模板权限体系及 `BasePlugin` 生命周期进行了完整适配与审查。
- **多轮安全自查**：逐项完成防越权（IDOR 白名单）、防内存耗尽（有界 LRU 缓存 + 并发请求合并）、防 SSRF / XSS、敏感配置隔离及匿名访客最小权限控制。
- **真机全流程实测**：已在 Halo 2.22.5 生产环境完成安装、启用、配置保存、内外网匿名访问、分页筛选、停用及卸载全生命周期验证。

---

## 核心功能特性

### 1. 上下双区块独立页面（`/bilibili` & `/bilibili/`）
- **顶部区域 · 推荐 UP 主**：支持配置多个推荐 UP 主 UID，自动拉取圆形头像、昵称、粉丝数与个人简介卡片，点击直达 UP 主个人空间（未配置时自动隐藏该区块）。
- **下方区域 · 我的收藏夹**：支持多收藏夹 Tab 切换、当页实时关键词筛选（按视频标题 / UP 主昵称）、16:9 高清封面卡片网格、播放量与时长角标以及分页浏览。
- **自适应主题与干净 URL**：内置深色 / 浅色模式自动适配；切换收藏夹与翻页时通过 `history.replaceState` 同步 URL 参数，默认首页保持干净的 `/bilibili` 路径不带冗余参数。

### 2. 免登录与多内容类型支持
- **免登录即可运行**：只需填写 B 站 UID 即可读取全部公开收藏夹；如需展示私密收藏夹，也支持选填 `SESSDATA`（非必要建议留空）。
- **收藏夹白名单 / 黑名单**：支持按收藏夹 ID 指定展示或排除特定收藏夹，同时兼容接口返回的 `media_id` 与浏览器地址栏中的 `fid`。
- **多内容类型兼容**：支持普通投稿（`BV`）、番剧 / 影视（`ss` / `ep`）与音频（`au`）收藏跳转；自动识别 UP 主已删除或下架的失效视频，支持**自动隐藏**或**灰态标记**。

### 3. 防盗链与图床加速
- **原生防盗链处理**：页面内置 `<meta name="referrer" content="no-referrer" />` 与 `referrerpolicy="no-referrer"`，直接加载 B 站图床无裂图。
- **WebP 缩放加速**：支持自动为 `hdslb.com` 图片追加 `@672w_378h_1c.webp`（视频封面）与 `@160w_160h_1c.webp`（UP 主头像），体积减少约 85%，显著提升首屏加载速度。

### 4. 安全防护与高可用缓存
- **防越权访问（IDOR 拦截）**：后端对请求传入的 `mediaId` / `fid` 执行严格白名单校验，任何不在允许展示列表中的收藏夹均直接返回 `403 Forbidden`，防止利用 `SESSDATA` 枚举隐藏收藏夹或把接口当代理。
- **匿名设备指纹自动管理**：自动从 B 站 `/x/frontend/finger/spi` 获取并缓存 `buvid3` / `buvid4`，解决服务器直连 B 站接口触发 HTTP `412` 风控拦截的问题。
- **有界 LRU 缓存 + 并发防击穿**：内置 200 条容量上限的 LRU 内存缓存、页码上限限制（`<= 100`）与同 Key 并发请求合并（In-Flight Deduplication），杜绝 OOM 内存耗尽与缓存过期瞬间的请求穿透；上游异常时自动降级保留旧缓存。
- **RBAC 细粒度权限隔离**：匿名访客仅被授予公开只读接口权限；诊断状态与缓存刷新接口收口至管理员控制台路径并受 Halo RBAC 角色模板约束，公开页面不透出内部异常堆栈细节。

---

## 第三方服务与数据说明

为保障用户与站点管理员的数据知情权，本插件涉及的外部请求与本地配置存储说明如下：

1. **第三方接口调用**：插件服务端仅向哔哩哔哩官方公开接口域名 `https://api.bilibili.com` 发起只读 HTTPS 请求（用于获取指定 UID 的公开收藏夹列表、收藏夹视频明细、推荐 UP 主公开资料卡片及匿名设备指纹 `buvid3`/`buvid4`），不会向任何其他第三方服务器上传站点或访客数据。
2. **第三方图片加载**：访客访问 `/bilibili` 页面时，浏览器会直接向哔哩哔哩官方图床（`*.hdslb.com`）加载视频封面与 UP 主头像（已配置 `no-referrer` 策略，不携带博客站点来源信息）。
3. **配置与凭证存储**：用户在插件后台填写的 `UID`、`SESSDATA`（可选）及过滤规则均保存在当前 Halo 站点自身的数据库配置（`ConfigMap`）中，仅在服务端内存用于组装上游请求，绝不会输出到前端页面或公开 API 响应中。

---

## 安装与配置

1. 前往 [Releases](https://github.com/Catpapadog/halo-bilibili-show/releases) 下载最新版本的 `.jar` 插件包（或参考下方「本地构建」自行打包）。
2. 登录 Halo 后台，进入 **「插件 → 安装插件」**，上传 `.jar` 文件并启用插件。
3. 点击插件的 **「设置」** 完成配置：
   - **账号与收藏夹配置**：
     - **B站用户 UID**（必填）：打开你的 B 站个人主页，网址中的纯数字即为 UID（请确保 B 站「空间 → 隐私设置」中已开启 **「公开我的收藏」**）。
     - **SESSDATA**（可选）：非必要请留空；仅在必须展示私密收藏夹时填写。
     - **指定 / 排除的收藏夹 ID**（可选）：多个 ID 用英文逗号分隔。
   - **推荐 UP 主配置（顶部区域）**：
     - 自定义区域标题与 **推荐 UP 主 UID 列表**（多个 UID 用英文逗号分隔）。
   - **页面与缓存配置**：
     - 自定义页面标题、收藏夹区域标题、每页显示数量（1–40）、是否隐藏已失效视频、封面 WebP 缩放加速以及缓存时长（默认 30 分钟）。
4. 访问 `https://你的域名/bilibili` 即可浏览，也可在 Halo 后台 **「外观 → 菜单」** 中添加 `/bilibili` 导航入口。

---

## 主题集成（Finder API）

主题模板中可直接通过 `bilibiliFinder` 获取数据（建议在模板中做好判空处理）：

```html
<!-- 获取推荐 UP 主 -->
<th:block th:with="ups=${bilibiliFinder.getRecommendUps()}">
  <div th:if="${ups != null}" th:each="up : ${ups}">
    <a th:href="${up.spaceUrl}" th:text="${up.name}">UP主名称</a>
  </div>
</th:block>

<!-- 获取收藏夹列表 -->
<th:block th:with="folders=${bilibiliFinder.getFolders()}">
  <div th:if="${folders != null}" th:each="folder : ${folders}">
    <span th:text="${folder.title}">收藏夹名</span>
  </div>
</th:block>

<!-- 分页获取视频列表（mediaId 传 null 默认读取第一个收藏夹） -->
<th:block th:with="result=${bilibiliFinder.getVideos(null, 1, 12)}">
  <div th:if="${result != null}" th:each="video : ${result.items}">
    <a th:href="${video.link}" th:text="${video.title}">视频标题</a>
  </div>
</th:block>
```

---

## REST API 接口

### 公开只读接口（已授权匿名访客访问）
- `GET /apis/api.bilibili.halo.run/v1alpha1/ups` — 获取推荐 UP 主列表
- `GET /apis/api.bilibili.halo.run/v1alpha1/folders` — 获取允许展示的收藏夹列表
- `GET /apis/api.bilibili.halo.run/v1alpha1/videos?mediaId={id}&page=1&size=20` — 分页获取指定收藏夹视频（强制校验 `mediaId` 白名单）

### 管理员接口（需超级管理员或拥有 `plugin:bilibili:manage` 权限）
- `GET /apis/console.api.bilibili.halo.run/v1alpha1/status` — 查看插件配置状态、抓取数量与上游错误诊断信息
- `POST /apis/console.api.bilibili.halo.run/v1alpha1/refresh` — 手动清空内存缓存并重新拉取数据

---

## 本地构建与自动化发布

- **环境要求**：`JDK 21`、`Gradle 8.x`
- **本地打包**：
  ```bash
  git clone https://github.com/Catpapadog/halo-bilibili-show.git
  cd halo-bilibili-show
  gradle build -x test
  ```
  构建产物位于 `build/libs/halo-bilibili-show-1.0.6.jar`。
- **GitHub Actions 自动发布**：仓库内置 `.github/workflows/release.yml`，推送 `v*` 格式标签（如 `git tag v1.0.6 && git push origin v1.0.6`）即可自动构建 `.jar` 并创建 GitHub Release。

---

## 更新日志与问题修复记录（Changelog）

### v1.0.6（当前版本）
- **修复未登录访客 / 外网访问接口 `403 Forbidden` 问题**：在 `roleTemplates.yaml` 中新增 `role-template-bilibili-anonymous` 并声明 `rbac.authorization.halo.run/aggregate-to-anonymous: "true"`，授权未登录访客只读访问 `/ups`、`/folders`、`/videos` 接口，解决内网登录态正常但外网 / 手机端提示「加载失败」的问题。
- **优化默认页面地址栏**：首次进入 `/bilibili` 浏览默认第一个收藏夹时不再拼接 `?mediaId=...` 参数，仅切换其他收藏夹或翻页时同步 URL 状态。
- **完善上架元数据与合规说明**：补齐 `Catpapadog` 开发者信息、`GPL-3.0` 协议文件、第三方服务与数据说明、AI Agent（Vibe Coding）开发及人工审查说明以及 GitHub Actions 自动构建脚本。

### v1.0.5
- **诊断接口权限收口**：将状态诊断端点迁移至管理员控制台路径 `GET /apis/console.api.bilibili.halo.run/v1alpha1/status` 并纳入 RBAC 角色模板管理，防止公开端点暴露内部状态。
- **公开页面异常脱敏**：移除向前端公开页面透出的上游原始错误堆栈信息，仅在后台日志与管理员接口保留诊断详情。
- **插件生命周期内存清理**：重写 `BilibiliPlugin#stop()` 方法，停用或卸载插件时主动清空缓存与并发状态表。

### v1.0.4
- **重构为上下双区块布局**：新增顶部「推荐 UP 主」展示区（对接 `/x/web-interface/card`）与下方「我的收藏夹」视频列表区，同步扩展 `GET /ups` 接口与 `bilibiliFinder.getRecommendUps()`。

### v1.0.3
- **修复 PF4J 插件类加载器序列化报错**：将 `WebClient` 响应反序列化从 `.bodyToMono(JsonNode.class)` 改为 `.bodyToMono(String.class)` 配合同级类加载器下的 `ObjectMapper.readTree()` 解析，彻底解决 `Type definition error: [simple type, class com.fasterxml.jackson.databind.JsonNode]`。

### v1.0.2
- **修复 B 站接口 HTTP `412` 风控拦截**：新增 `/x/frontend/finger/spi` 自动拉取并缓存匿名设备指纹 `buvid3` / `buvid4`。
- **修复收藏夹 ID 匹配偏差**：支持同时匹配接口 `media_id` 与网页 URL 中的 `fid`，并增加单收藏夹元数据兜底查询逻辑。

### v1.0.1
- **安全与高并发加固**：新增 `mediaId` 白名单防越权校验、200 条有界 LRU 缓存与同 Key 并发防击穿合并、`SESSDATA` SHA-256 缓存指纹隔离。
- **修复大图与大容量响应限制**：`WebClient` 缓冲区提升至 `4MB`（解决 `pageSize=40` 时触发 `DataBufferLimitException` 的问题），增加 10 秒超时控制、番剧/音频多类型链接解析、WebP 图床缩放加速以及 `/bilibili/` 尾部斜杠路由兼容。
