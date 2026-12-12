# DevFlow Open API（本地认证试验）

DevFlow 自行签发并校验 API Key。当前密钥绑定到一个 DevFlow 本地账号，调用时同时检查密钥范围和该账号当前的租户、项目权限。msgFlow 应为每位使用者使用其本人授权的密钥；不要以一个管理员密钥冒充其他用户，也不要将密钥放入消息、链接或日志。

当前实现已在本地共享库及隔离测试环境验证，试点/生产的分库启动闸门仍关闭；两产品已在本地隔离环境通过 HTTPS、独立 MySQL 和浏览器联调，实际部署环境仍待验收。本地认证与可选 OIDC 已完成模拟身份共存测试，真实身份服务尚未联调。 当 `yun.oidc.mode=off` 时，残留的在线身份校验开关不会装配 OIDC 校验器或影响本地登录；启用 OIDC 后仍需提供有效配置并按要求启用在线校验。

## 本地账号交接配置

DevFlow 服务端启用 `devflow.local-auth.enabled=true`、`yun.oidc.mode=off`、`devflow.authorization.mode=database`、`devflow.project.api.enabled=true`、`devflow.work-item.api.enabled=true`。使用 msgFlow 讨论交接还需启用 `devflow.msgflow.open-api.enabled=true`，设置 `devflow.msgflow.open-api.origin`、`devflow.msgflow.open-api.key` 和所需的 `devflow.msgflow.open-api.networks`。该密钥由 msgFlow 配置并提供给 DevFlow，与本页下文的 DevFlow 用户 API Key 是两个独立凭据。

msgFlow 是可选集成。配置缺失、格式无效或项目／工作项能力未启用时，DevFlow 会记录不含凭据的告警并关闭讨论交接入口，本地登录和其他核心业务继续启动；修正配置并重启后再启用。配置有效但 msgFlow 服务不可达时，相关交接请求返回服务不可用，独立业务仍可使用。启动时的配置检查不测试网络连通性，也不证明跨产品联调通过。

msgFlow 恢复交接使用 `#/msgflow-import?id=…&secret=…&mode=link` 指定关联已有工作项，DevFlow 页面禁止在该模式直接创建；普通的 `id`、`secret` 链接仍支持新建。恢复交接需同时更新两端前端。

DevFlow 前端默认显示本地登录；构建时配置 `VITE_OIDC_AUTHORITY` 和 `VITE_OIDC_CLIENT_ID` 后，还会显示统一身份登录入口。服务端需启用本地认证，若同时启用 OIDC，须按组合安全链配置；统一身份配置异常或暂不可用不会阻止使用本地登录。`VITE_LOCAL_AUTH=false` 是保留的旧部署选项，会隐藏本地入口，不适合要求独立本地登录的产品部署。工作项返回讨论的浏览器地址可在 DevFlow 服务端运行时设置 `devflow.msgflow.public-origin`，填写员工浏览器可访问的 msgFlow HTTPS 根地址；它可以与服务端调用 Open API 的内部地址不同。修改该地址不需要重建前端。旧部署仍可使用构建时的 `VITE_MSGFLOW_ORIGIN`；如两者都有，以服务端公开地址为准。两者都未配置时不显示返回讨论入口。

首次部署应先审阅交付包中 `schema-preview.json` 的租户、项目、工作项与本地账号表结构，确认空的独立测试库及数据库权限。配置 `SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME` 和 `SPRING_DATASOURCE_PASSWORD` 后，可由部署者执行 `java -jar devflow-app.jar --devflow-migrate=core,local-auth`；该命令会实际变更目标数据库，不能用于未确认的现有业务库。迁移成功后，在同一共享测试库上：

1. 交互运行 `java -jar <devflow-app.jar> --devflow-bootstrap-account`，创建首个本地账号。
2. 交互运行 `java -jar <devflow-app.jar> --devflow-bootstrap-tenant`，验证该账号的密码后创建首个租户，并将账号设为租户管理员。
3. 以该账号登录，通过项目创建入口创建项目；创建者获得项目所需的初始权限。

两个初始化命令分别仅允许在对应数据未初始化时执行，密码通过终端输入，不接受重定向。Windows 终端如果中文提示乱码，可先执行 `chcp 65001`。上述共享库流程已在临时 MySQL 和 Windows 交互式终端测试，并使用引导账号登录打包服务、创建项目；这不代表实际部署环境已经验收。应用仍受试点/生产隔离启动闸门限制；请勿在已有业务数据的环境上直接尝试。

隔离模式的控制库初始化另见[租户模块数据库迁移入口](../architecture/2026-12-04-tenant-module-migration.md)：先执行 `--devflow-migrate-control`，再使用相同的首账号和首租户命令。该路径目前通过临时 MySQL 和模拟终端验证，尚未通过真实终端及实际部署验收。

完成首个本地账号初始化后，服务器运维人员可以在已配置**控制库**连接的交互终端运行 `java -jar <devflow-app.jar> --devflow-provision-account`，创建其他本地账号。新账号初始没有租户成员资格和项目权限；重复登录名会被拒绝。该命令不接受附加参数或非交互式输入，须限制服务器及控制库访问权限。

已有首个租户后，服务器运维人员可在同一控制库环境运行 `java -jar <devflow-app.jar> --devflow-provision-tenant`，输入已有本地账号的登录名、密码、新租户标识和名称。系统验证账号后，在同一事务中建立新租户、成员资格和租户管理员；标识重复时不会覆盖现有租户。命令不接受附加参数或非交互式输入，权限来源于服务器和控制库访问，须限制运维权限。该命令不会创建本地账号、租户业务数据库、模块账号或执行模块迁移；这些资源需按部署流程另行准备。`tenant-module` 模式会在写入前检查新租户和已有启用租户所需的模块资源及迁移历史；应使用包含所有这些资源的完整应用配置。成功开通后，已运行的实例须加载相同资源配置并重启。具体步骤见[租户模块数据库迁移入口](../architecture/2026-12-04-tenant-module-migration.md)。这些检查不解除试点/生产启动保护。

2026-12-10：当前源码打包后，使用临时 MySQL 和 Windows 伪终端验证首个账号、首个租户、新增租户及错误密码拒绝，核对两个租户的成员和管理员记录。Windows 终端中文提示出现乱码时，运行 `chcp 65001` 后可正常显示；错误密码会输出异常堆栈。该次使用测试账号和本机数据库，非正式环境验收。

本地登录后，租户管理员可通过顶部“成员管理”创建账号、分页查看本地成员，并停用或恢复成员在当前租户的资格。创建成员不会自动授予项目权限，项目管理员仍需在项目成员设置中按登录名搜索并授权。管理员成员不能通过此入口停用，停用与恢复会记录操作者和时间；目前尚无管理员密码重置入口。

已有本地账号可在“成员管理 → 添加成员”中选择“添加已有账号”，按准确登录名加入当前租户，无需输入该账号密码。只有当前租户管理员可操作；账号须为启用状态，已加入或已停用成员需要在成员列表中处理，不能重复添加。添加本身不授予任何项目权限。该路径已做组件测试和临时 MySQL 双租户接口测试，真实部署浏览器体验尚未验收。

停用只改变当前租户的成员资格，不会禁用账号、撤销其全部会话或 API Key，也不会删除历史项目授权；其他租户不受影响。通过其他有效身份或跨中心邀请获得的访问需另行管理。恢复后，仍有效的会话、密钥和原项目授权可能再次生效，界面会在操作前提示管理员确认。

## 创建及撤销密钥

已登录的 DevFlow 本地用户可通过顶部“API 密钥”创建、查看和撤销自己的密钥；新密钥仅在创建后显示一次。也可使用自己的会话令牌调用：

```http
POST /api/local-auth/api-keys
Authorization: Bearer <本地会话令牌>
Content-Type: application/json

{"name":"msgFlow","scopes":["work-items:read","requirements:read"],"validDays":30}
```

成功返回 `201`，包含 `id` 和 `secret`；密钥明文仅在创建响应中返回。`validDays` 为 1–90，按实际需要选择最小范围。撤销：

```http
DELETE /api/local-auth/api-keys/<密钥ID>
Authorization: Bearer <本地会话令牌>
```

撤销只作用于当前账号拥有的密钥。账号被禁用时，其密钥不能使用；使用内部禁用操作还会撤销该账号的密钥。

本地用户可在工作台顶部选择“修改密码”，验证当前密码后设置新密码。修改成功会使该账号的所有本地登录会话失效并要求重新登录；现有 API Key 不会随改密自动撤销，需要时应在“API 密钥”中单独撤销。当前界面与数据库路径已做本地测试，实际部署验收仍待完成。

忘记密码时，具有服务器及数据库操作权限的部署管理员可在已配置数据库环境变量的交互终端执行 `java -jar <devflow-app.jar> --devflow-reset-local-password`；Docker Compose 环境需使用带终端的 `docker compose exec devflow-api java -jar /app/devflow.jar --devflow-reset-local-password`。按提示输入登录名并再次输入确认，再输入两次新密码；命令不接受额外参数或非交互输入。成功后该账号当前会话和 API Key 失效，需重新登录并重新签发所需密钥；其他账号不受影响。支持共享库和 `tenant-module` 模式，隔离模式下必须将 `SPRING_DATASOURCE_URL` 指向已迁移的控制库；不支持重置已停用账号。隔离模式下已使用临时 MySQL 与模拟终端验证，真实交互终端和实际部署尚未验收；该命令授权来自服务器及数据库访问，需限制操作权限并按运维流程记录。

## 业务查询

### 发现可访问的租户和项目

具有 `work-items:read`、`requirements:read` 或 `test-cases:read` 范围的密钥可查询所属的有效租户，以及在该租户内有查看权限的项目：

```http
GET /api/open/v1/tenants?limit=50
X-API-Key: <密钥明文>
```

```http
GET /api/open/v1/tenants/<租户ID>/projects?limit=50
X-API-Key: <密钥明文>
```

两个接口的 `result.items` 分别包含租户 `id.value`、`name`，以及项目 `project.tenantId.value`、`project.localId`、`name`。每页默认 50 条，允许 1–100 条；若 `result.nextCursor` 非空，下一页通过 `after` 原样传入。租户列表仅包含密钥所有者当前所属且启用的租户；项目列表仅包含该租户中当前有查看权限的项目。项目被撤权后不再返回。每次读取具体需求或工作项时仍会重新验证对应的范围和项目权限。

已接受的跨中心邀请通过所属租户单独查询：

跨中心项目邀请可由受邀人在项目入口选定自己的所属组织，展开“我的邀请信息”，复制信息交给项目管理员；管理员在目标项目的“跨中心邀请”中粘贴并填充，再选择权限和有效期。分享内容只有身份签发方、账号标识和所属租户，不包含登录令牌或 API Key；信息本身不授予权限，创建、接受和访问仍由服务端校验。当前交互已做组件测试，尚未在真实部署浏览器验收。

```http
GET /api/open/v1/tenants/<所属租户ID>/invited-projects?limit=50
X-API-Key: <密钥明文>
```

结果仅包含当前仍可查看的受邀项目，项目中的 `tenantId` 是项目归属租户。`nextCursor` 非空时，下一页将其中的 `ownerTenant`、`projectId`、`id` 分别作为 `afterTenant`、`afterProject`、`afterId` 同时传入；邀请记录分页中可能出现空结果页，应根据游标继续查询。邀请被撤销或过期后不再返回。

msgFlow 的“引用研发事项”选择器可使用上述目录接口：输入本人 DevFlow API Key，读取并选择所属租户，再选择本租户项目或点击“查看受邀项目”；列表支持加载更多。搜索可选择单一类型或“全部类型”；后者并行查询密钥已授权的需求、任务/缺陷和测试用例，支持数字、编号或标题，各类型分页分别推进。查询失败时清空结果并提示重试，避免显示无法确认的数据。密钥仅用于当前弹窗，修改密钥或关闭弹窗会清除目录和搜索结果。接口代理及页面已做模拟测试，实际部署环境的跨产品联调仍待完成。

本地契约验证可在 msgFlow 仓库执行 `pwsh -NoProfile -File tools/test-devflow-directory-network.ps1 -DevFlowRepository <DevFlow仓库路径>`。该测试启动临时 MySQL 与 DevFlow HTTP 服务，由 msgFlow 代理逻辑读取真实目录，并检查无效密钥和无权租户；调用 msgFlow 控制器时使用测试身份，网络传输使用测试 RestTemplate。它不验证浏览器、msgFlow HTTP 登录链路、TLS 或实际部署环境。

### 需求与工作项

```http
GET /api/open/v1/tenants/<租户ID>/projects/<项目ID>/work-items/<工作项UUID>
X-API-Key: <密钥明文>
```

```http
GET /api/open/v1/tenants/<租户ID>/projects/<项目ID>/work-items/search?q=TASK-1
X-API-Key: <密钥明文>
```

搜索支持标题、`TASK-1`、`BUG-001` 或数字片段，结果包含 UUID、显示编号、标题和类型，每页最多 25 条；有下一页时传入 `before=<nextCursor>`。搜索范围限定为指定且有权访问的项目。

```http
GET /api/open/v1/tenants/<租户ID>/projects/<项目ID>/requirements/<需求UUID>
X-API-Key: <密钥明文>
```

```http
GET /api/open/v1/tenants/<租户ID>/projects/<项目ID>/requirements/search?q=REQ-1
X-API-Key: <密钥明文>
```

需求搜索支持标题、`REQ-1` 或数字片段，结果包含 UUID、需求编号、标题和版本，每页最多 25 条；有下一页时传入 `after=<nextCursor>`。

分别需要 `work-items:read` 和 `requirements:read`。缺失、过期或已撤销的密钥返回 401；范围不足或账号无项目访问权返回 403。API Key 不能用于本地用户会话接口或普通业务 API。

### 创建工作项或缺陷

```http
POST /api/open/v1/tenants/<租户ID>/projects/<项目ID>/work-items
X-API-Key: <用户密钥>
Content-Type: application/json

{"id":"<客户端生成并持久保存的UUID>","title":"待处理事项","type":"TASK"}
```

`type` 为 `TASK` 或 `DEFECT`。需要独立勾选 `work-items:write`，服务端仍按密钥所属用户检查项目创建权限；读取目录和查询事项还需另行授权读取范围。请求超时后应使用同一 UUID 和相同内容重试，重复请求返回同一工作项；同一 UUID 对应不同内容、项目或创建人时返回 409。密钥撤销或权限变更后再次请求会重新校验。此入口目前只创建标题和类型，不自动保存消息来源关联；msgFlow 的创建交互和实际部署联调仍需完成。

msgFlow 已提供 `POST /api/devflow/open/work-items/create` 服务端代理，需登录 msgFlow 并在 `X-DevFlow-Api-Key` 中提供当前用户的 DevFlow 密钥。正文为 `{"tenant":"…","project":"…","id":"<UUID>","title":"…","type":"TASK"}`。服务端不保存或返回密钥；DevFlow 拒绝授权时返回 424，幂等冲突返回 409，连接失败或响应异常返回 502。调用方应保留原始请求以便结果不确定时原样重试。

本地跨产品验证以临时 MySQL 和真实 DevFlow HTTP 服务执行创建、只读密钥拒绝、重复提交和冲突测试；msgFlow 控制器的登录身份与网络传输使用测试替身，不覆盖 msgFlow 正式 HTTP 登录、TLS、浏览器或实际部署。

### 使用讨论授权创建并关联

启用现有 msgFlow 讨论接入后，持 `work-items:write` 的用户密钥可调用 `POST /api/open/v1/tenants/<租户ID>/projects/<项目ID>/msgflow-discussions/confirm`，正文包含 `grantId`、`secret`、`workItemId`、`title`、`type`、`description`。DevFlow 验证讨论授权及用户当前的项目查看、创建和修改权限，复用既有交接处理。返回 `LINKED` 表示关联完成；`CREATED_PENDING` 表示工作项已创建但关联尚未确认，应保留同一请求原样重试。讨论授权密钥仅作为请求正文传递，不应写入消息或日志。

msgFlow 提供代理 `POST /api/devflow/open/discussions/confirm`，请求头为 `X-DevFlow-Api-Key`，正文为 `{"tenant":"…","project":"…","confirmation":{...}}`。需要有效的 msgFlow 登录；授权失败返回 424，冲突返回 409，服务不可用返回 502。

关联完成后，持 `work-items:write` 的用户密钥可调用 `POST /api/open/v1/tenants/<租户ID>/projects/<项目ID>/msgflow-discussions/publish`，正文包含 `grantId`、`secret`、`workItemId`。DevFlow 再次检查当前项目权限和工作项，并使用其 msgFlow 产品 API Key 请求在原会话发布入口；重复请求不会重复发送。成功返回 204。该操作不创建工作项；失败或响应未确认时可对同一参数单独重试。msgFlow 对应代理是 `POST /api/devflow/open/discussions/publish`，仍需有效 msgFlow 登录和本人 DevFlow 密钥。授权失效或网络不可用时需核对状态；链接不授予接收者 DevFlow 权限。

2026-12-03：使用临时 MySQL、真实 msgFlow HTTPS 授权服务及 DevFlow MockMvc 测试 API Key 确认，覆盖只读密钥和登录令牌拒绝、关联失败后的原请求重试、项目权限撤销及恢复、重复请求与来源查询。另使用真实 Chromium、msgFlow 测试服务、DevFlow 可执行包及各自的临时 MySQL 验证直接创建、模拟响应丢失后原样重试与来源查询；测试服务间通过本地 HTTPS 代理连接。此结果不代表实际部署环境验收。

### 测试用例

启用测试管理模块后，具有 `test-cases:read` 的密钥可以在有权查看的项目中查询测试用例：

```http
GET /api/open/v1/tenants/<租户ID>/projects/<项目ID>/test-cases/search?q=CASE-1
X-API-Key: <密钥明文>
```

也可将 `search?q=CASE-1` 替换为测试用例 UUID 查询单条摘要。搜索支持标题、`CASE-1` 或数字片段，每页最多 25 条；`result.nextCursor` 非空时通过 `after` 原样传入下一页。结果包含 UUID、显示编号、标题和版本，不包含测试步骤或预期结果。此接口只读，调用时仍检查账号当前项目权限。

本地验证：临时 MySQL 和应用 MockMvc 覆盖用例创建、按编号搜索、摘要读取、范围不足和项目查看权限撤销；密钥服务和前端范围选择有针对性测试。msgFlow 已增加测试用例搜索代理与引用选择器，使用用户提供的密钥生成指向 DevFlow 的用例链接；代理和模拟页面测试已覆盖。另在临时 MySQL 中创建用例，以真实 DevFlow 本地 HTTP 服务和 msgFlow 代理验证 CASE 查询、密钥范围不足及无 msgFlow 身份拒绝。该网络测试使用模拟的 msgFlow 身份和 HTTP 客户端，不覆盖 msgFlow 正式 HTTP 登录、TLS、浏览器或实际部署环境。

两个产品的本地用户和租户标识独立。msgFlow 需要为当前登录用户建立经本人授权的 DevFlow 密钥绑定，并安全保存与调用；不能把 msgFlow 用户名或租户 ID 当作 DevFlow 身份凭证。调用链故障时应明确提示，不能回退到共享高权限密钥。

## msgFlow 查询入口（当前阶段）

msgFlow 已增加可选的工作项查询入口。配置 `msgflow.devflow.apikey.enabled=true`、`msgflow.devflow.origin` 和按部署网络要求填写 `msgflow.devflow.networks` 后，已登录的 msgFlow 用户可以调用：

```http
POST /api/devflow/open/work-items/lookup
X-DevFlow-Api-Key: <该用户的 DevFlow API Key>
Content-Type: application/json

{"tenant":"<DevFlow租户ID>","project":"<DevFlow项目ID>","workItemId":"<工作项UUID>"}
```

请求须遵守 msgFlow 自身会话与 CSRF 保护；密钥只用于本次请求，msgFlow 不持久化、不回传该密钥。结果仅包含工作项 ID、标题和类型。DevFlow 身份、租户和项目权限以密钥及请求中的 DevFlow 标识为准，不要求与 msgFlow 标识相同。DevFlow 拒绝授权、密钥失效或工作项不可见时，入口返回 424；连接异常返回 502。

msgFlow 的“引用研发事项”选择器可在会话中使用上述接口，将选中事项的 DevFlow 链接插入待发送消息；引用现有事项不会自动创建双向业务关联或向接收者提供访问权限。密钥仅保留在打开的弹窗内，关闭弹窗或切换会话后清除；用户需要再次输入。直接创建并关联讨论的流程及发送回会话的验证范围见上文；持久化密钥绑定和两个实际部署实例之间的网络与权限配置尚未验收。

如需将选中的原讨论关联到已有任务或缺陷，使用 msgFlow 的讨论交接入口，在 DevFlow 选择项目后选择“关联已有工作项”，搜索并确认目标。此流程使用原有短期讨论授权，要求 DevFlow 项目的查看和修改权限；失败或结果未确认时可重试，成功后可从工作项访问原讨论。此能力目前不支持关联已有需求，跨产品实际部署联调仍待完成。

msgFlow 提供 `POST /api/devflow/open/work-items/search`，请求头使用 `X-DevFlow-Api-Key`，正文为 `{"tenant":"…","project":"…","query":"TASK-1","before":null}`。

需求查询入口为 `POST /api/devflow/open/requirements/search`，正文为 `{"tenant":"…","project":"…","query":"REQ-1","after":null}`，使用同一个密钥请求头和 msgFlow 会话验证。


2026-12-03：msgFlow 对需求、工作项和测试用例查询均校验上游重复分页游标；上游响应异常时代理返回 502，不作为空结果处理。适配层测试 10 项通过；尚未在两套实际部署环境联调。


## 查询密钥授权身份

`GET /api/open/v1/me` 使用 `X-API-Key`，返回当前密钥所属本地账号的 `accountId`、`username` 和 `scopes`；响应不缓存，不返回密钥。未提供有效密钥时返回 401，普通登录令牌不能调用。此接口用于接入方核对授权身份，不能代替每次业务请求的项目权限检查。当前仅本地认证模式可用；msgFlow 选择器通过代理调用此接口显示账号和授权范围，尚未持久化绑定密钥。临时 MySQL 和 MockMvc 覆盖有效密钥与普通登录令牌拒绝；真实部署尚未验收。

2026-12-03：msgFlow 读取租户前通过用户提供的密钥查询 DevFlow 授权身份，并在选择器显示账号与可读取范围；修改密钥或关闭窗口清除显示。适配层 11 项测试、选择器模拟测试以及独立 DevFlow HTTP + 临时 MySQL 联调通过，包含未登录和无效密钥拒绝。真实浏览器视觉和实际部署联调尚未验收。

2026-12-03：msgFlow 选择器根据 DevFlow 密钥的读取范围启用需求、工作项与测试用例类型，自动选择可用类型；密钥变更会清除之前的授权状态。选择器模拟测试覆盖范围切换。服务端仍逐次检查真实权限，尚未完成真实浏览器视觉验收。

2026-12-03：分库实验以受限 MySQL 项目库和工作项库连接实际交接控制器及租户路由服务，测试创建工作项、同一请求重试、来源回查、跨租户和成员撤权拒绝；msgFlow 授权及来源接口使用测试替身，未运行两个产品之间的真实网络。该实验未接入应用装配根，不能证明分库启动或试点部署可用，现有启动闸门保持关闭。

2026-12-03：工作项流程、接手和转交的应用装配改为依赖项目公开的访问和主体资格接口。受限 MySQL 分库测试覆盖装配后的读取、跨租户拒绝及成员撤权；租户路由服务仍未接入实际应用启动，试点启动闸门保持关闭。

2026-12-03：工作项创建和查询的租户路由只接收工作项库，通过项目公开接口获取访问与人员资格。分库实验中路由器的资源清单仅配置两个租户的工作项库，项目权限由独立项目库提供；覆盖交接创建、重试、来源查询、跨租户拒绝、撤权和测试缺陷关联。

2026-12-03：增加分库模式下的部分 Spring 装配，包括项目访问、项目目录、工作项创建和查询及受限连接池；隔离 MySQL 测试使用两个租户的项目与工作项专用账号，验证上下文中创建、查询、描述、跨租户拒绝、撤权和连接池关闭，并回归共享测试模式的本地登录与核心业务。应用的其他路径尚未全部隔离，现有启动闸门仍禁止分库模式，因此这不代表可启动分库试点或完成双产品分库联调。

2026-12-03：分库装配增加工作项状态规则、接手和转交服务；这三个路由只取得工作项库，并使用项目公开的访问及人员资格接口。临时 MySQL 测试覆盖 Spring 装配、规则变更与重复请求、接手与转交、跨租户隔离及撤权；其他工作项路由仍需继续接入，分库启动闸门保持关闭。

2026-12-03：分库装配增加项目迭代、版本、里程碑以及工作项目标关联、层级和依赖接口。临时 MySQL 验证两个租户的数据隔离、权限撤销、目标关联及目标变更并发冲突；工作项路由通过项目公开接口读取和锁定目标。相关验证在独立源码快照中执行，不代表完整应用已支持分库启动。

2026-12-03：分库装配补充项目层级、项目邀请以及里程碑与版本关联。隔离 MySQL 测试覆盖项目层级、邀请列表、同编号目标在两个租户中分离、关联重复请求、跨租户访问与权限撤销。其他应用路径仍需接入分库路由，实际分库启动与双产品分库浏览器联调尚未完成。

2026-12-03：项目访问上下文的应用装配改为依赖项目访客访问公开契约，移除对共享库具体实现的直接要求；当前工作区的上下文、交接控制器及启动闸门测试通过。包含该改动的 DevFlow 源码快照可执行包与 msgFlow 包在临时 MySQL 浏览器场景通过；快照不代表当前全部工作区改动已打包或实际部署验收。分库路由、迁移和应用装配尚未完成。

2026-12-03：工作项 JDBC 服务的装配改为分别依赖项目访问和人员资格公开接口。独立受限账号的 MySQL 实验验证此装配可创建工作项并拒绝跨租户访问；包含该改动的源码快照包完成两产品浏览器回归。当前工作区的相关授权和控制器测试通过。分库模式尚未接入应用启动，本实验不代表正式或试点部署可用。

2026-12-03：本地 MySQL 与 MockMvc 覆盖工作项写入范围、只读密钥拒绝写入、无创建权限拒绝、幂等重试及冲突；密钥管理控件测试和前端类型检查通过。尚未完成真实浏览器视觉验收、msgFlow 写入接入或实际部署联调。

2026-12-04：基于当前工作区重新打包 DevFlow 后，使用 msgFlow 可执行包、构建后的 DevFlow 前端、临时 MySQL 和测试 HTTPS 执行双产品浏览器测试。覆盖个人 API Key 授权、创建工作项、模拟响应丢失后的幂等重试、分享链接、返回讨论、密钥撤销与双方权限边界，测试通过。验证使用本地测试数据与共享数据库模式，不代表正式环境、生产分库或真实网络故障已验收。

## 创建需求

本地账号可单独为密钥勾选“创建需求”（`requirements:write`）；此权限默认不勾选，也不自动包含需求查询权限。调用者仍须具备目标租户和项目的访问权限及需求编辑权限。需求模块不可用时接口返回 503。

```http
POST /api/open/v1/tenants/<租户ID>/projects/<项目ID>/requirements
X-API-Key: <用户密钥>
Content-Type: application/json

{"id":"<客户端生成的UUID>","title":"需求标题","description":"需求说明"}
```

客户端必须提供 UUID；结果不确定时使用相同 UUID、项目和内容重试。相同请求返回原始需求版本，相同 UUID 对应不同内容或同库存储中的其他项目时返回 409；密钥失效返回 401，范围或项目权限不足返回 403。读取需求和项目目录还需相应读取范围。该入口不自动关联消息来源；当前已在本地 MySQL 和 MockMvc 验证，msgFlow 的创建交互及实际部署间联调尚未完成。

2026-12-04：msgFlow 增加 `POST /api/devflow/open/requirements/create` 代理，需 msgFlow 已登录，并在 `X-DevFlow-Api-Key` 中逐次提供本人密钥；正文为 `{"tenant":"…","project":"…","id":"<UUID>","title":"…","description":"…"}`。代理校验 DevFlow 返回的项目、版本及内容，仅返回 ID、标题和版本；不持久化密钥或返回需求说明。失效或无权限映射为 424，幂等冲突为 409，上游故障为 502；结果不确定时须原样重试。适配层测试 17 项通过；临时 MySQL、真实 DevFlow 本地 HTTP 和 msgFlow 代理代码覆盖创建、只读拒绝、重试、冲突及未登录拒绝。该测试的 msgFlow 身份和网络客户端为测试替身，未覆盖 msgFlow HTTP 登录、TLS、浏览器或实际部署；msgFlow 界面入口与消息来源关联尚未实现。

2026-12-04：增加需求讨论来源关联的后端接口。DevFlow 的 `POST /api/open/v1/tenants/{tenant}/projects/{project}/requirements/{id}/discussion-link-access` 要求用户密钥具备 `requirements:write`，并校验需求存在、项目可见和需求编辑权限；不修改需求。msgFlow 的 `/api/devflow/open/requirements/discussion-source/link` 和 `/read` 逐次使用用户提供的 `X-DevFlow-Api-Key`，分别校验需求关联权限或读取权限，并检查选中消息可见性。关联记录存于 msgFlow 工作流库，不保存消息正文或密钥；启用需同时配置工作流、个人 API Key 接入和 `msgflow.modules.workflow.object-links.enabled=true`，并应用工作流库 V6 迁移。当前同一消息租户下每个需求最多关联一组消息，重复同一请求幂等，不同来源返回冲突。DevFlow 临时 MySQL + MockMvc 验证授权、范围及撤销；msgFlow 控制器使用测试替身，存储使用 H2 测试。双产品 HTTP、MySQL 迁移及界面入口尚未验证或完成。

2026-12-04：msgFlow 的研发事项选择器支持将当前会话所选消息关联到已存在的需求；该操作仅在关联服务启用且用户密钥同时包含需求读取、写入范围时显示。关联未确认时可原样重试，关闭选择器清除密钥。jsdom 交互测试及模拟接口的 Chromium 1366/1920 布局测试通过；尚未完成真实双产品端到端联调，也未在 DevFlow 需求详情中展示来源。

2026-12-04：关联存储的 MySQL V6 建表脚本及读写测试通过，验证对象类型、两侧租户隔离、重复写入和冲突；独立 DevFlow HTTP 与临时 MySQL 测试验证 msgFlow 关联控制器调用时的需求读写范围及未登录拒绝。HTTP 测试中的 msgFlow 身份、消息可见性和关联存储仍为测试替身；MySQL 测试单独运行，不构成完整双产品端到端验收。

2026-12-04：配置前端 `VITE_MSGFLOW_ORIGIN` 后，需求详情可打开 msgFlow 的需求来源入口；跳转地址只包含租户、项目和需求 UUID，不携带密钥或内容。msgFlow 用户输入具备 `requirements:read` 的个人密钥后，服务端检查双方权限并展示关联消息；展示期间重新核验，关闭关联时清除内存中的密钥。需求组件测试、链接解析及模拟接口 Chromium 1366/1920 测试通过，含撤权后隐藏来源；真实部署间端到端验证尚未完成。

2026-12-04：使用两产品本地可执行包、各自临时 MySQL、测试 HTTPS 和真实浏览器，完成需求创建、选择消息并关联、从 DevFlow 需求返回 msgFlow 查看讨论及密钥撤销后隐藏来源的端到端测试。该验证使用测试账号和本机网络，不代表正式环境、生产身份或生产数据隔离已验收。

2026-12-04：msgFlow 的讨论草稿创建窗口支持直接创建需求并关联所选消息，创建前核验消息可见性；结果不确定时以同一 UUID、标题、内容及来源重试。两产品本地可执行包、独立临时 MySQL、测试 HTTPS 与真实浏览器验证通过：从消息创建需求、模拟关联成功响应丢失并重试、从需求返回讨论、撤销密钥后隐藏来源。该流程尚未在正式环境验收；未确认请求仅在当前页面内保留，关闭或刷新后需使用显示的需求标识到 DevFlow 核对。

2026-12-04：需求创建结果未确认时，msgFlow 在当前浏览器会话保留当前用户的需求定位和消息标识，刷新后可打开 DevFlow 核对或重新输入密钥重试关联；不保存密钥、需求内容或消息正文。若需求实际上未创建，重试关联不会创建需求，界面提示先核对。两产品本地打包浏览器测试覆盖关联响应丢失、刷新、恢复并重试、回看和撤销；恢复入口在 1366/1920 宽度检查通过。浏览器会话存储不可用或被清除时，仍需使用需求标识手工核对。

2026-12-04：整理消息后可直接选择创建需求，不再要求先创建工作项交接授权。两产品本地打包浏览器测试中模拟交接授权能力返回 404，验证需求创建、关联、刷新恢复、讨论回看和密钥撤销；该测试使用了执行期间打包的源码，工作区并发变动后的全部代码尚未联合验收。

2026-12-04：启用需求关联时，消息选择入口明确标注可整理需求或工作项；创建需求结果未确认时，离开草稿和刷新页面均提示，恢复入口仍可用于重新关联。19 项消息界面回归、2 项需求创建状态机测试和本地双产品打包浏览器场景通过；浏览器覆盖拒绝离开、刷新后恢复、关联及撤销。正式部署尚未验收。
