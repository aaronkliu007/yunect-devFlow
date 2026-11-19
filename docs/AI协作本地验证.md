# AI 协作本地验证

本说明用于开发验证。浏览器演示服务的身份、业务数据和模型结果均为本地模拟，数据仅保存在进程内；不得用于真实账户、真实项目数据或部署环境。后端自动化测试使用独立的 MySQL 测试容器、测试签名令牌和模拟模型，属于另一条验证链路。

## 浏览器演示

在 `devflow-web` 目录打开两个 PowerShell 窗口。第一个启动模拟服务：

```powershell
node devtools/mock-workflow.mjs
```

第二个启动前端预览：

```powershell
$env:VITE_OIDC_AUTHORITY = 'http://127.0.0.1:8080'
$env:VITE_OIDC_CLIENT_ID = 'devflow-local'
pnpm install --frozen-lockfile
pnpm build
pnpm exec vite preview --host 127.0.0.1 --port 4173
```

访问 `http://127.0.0.1:4173`，通过模拟登录进入 AI 协作，填写演示需求并生成建议。输入租户和项目标识后，可通过“查看我的生成记录”打开最近 50 条记录；该列表只包含当前登录人自己在该项目发起的运行。模拟服务重启后数据清空。此流程不调用 OpenAI、DeepSeek 或公司模型，也不验证真实后端的持久化与授权。

## 后端验证

需要 Java 21、Maven、Docker 和可访问已发布 Foundation 制品的 Maven 配置。仓库根目录执行：

```powershell
mvn verify
```

`SecureWorkflowTest` 使用隔离的 MySQL 容器、测试签名令牌和本地模拟模型，覆盖身份、授权、需求版本、生成、人工修订和权限撤销。测试数据和密钥仅用于测试。

身份、租户和项目的授权查询采用字节级精确匹配；测试包含标识末尾空格的拒绝场景，避免 MySQL 排序规则把不同标识误判为同一个授权对象。生成记录列表会重新检查项目和资料权限。

## 浏览器与真实后端联合验证

仅在本地开发机使用。三个窗口依次运行，确认前一步已启动后再进行下一步；8080、8082、4173 端口需空闲。使用的测试账户、模型和数据库均为临时模拟资源。

1. 在 `devflow-web` 目录运行 `node devtools/mock-workflow.mjs`，启动模拟身份服务。
2. 在仓库根目录设置 `$env:DEVFLOW_LOCAL_FULL_STACK='1'`，运行 `mvn -pl devflow-app -am test '-Dtest=LocalFullStackHarness' '-Dsurefire.failIfNoSpecifiedTests=false'`。等待 `LOCAL_FULL_STACK_READY`；测试应用只监听本机 8082，使用临时 MySQL 容器并在最多四分钟后退出。
3. 在 `devflow-web` 目录设置 `$env:DEVFLOW_TEST_BACKEND_PORT='8082'`、`$env:VITE_OIDC_AUTHORITY='http://127.0.0.1:8080'` 和 `$env:VITE_OIDC_CLIENT_ID='devflow-local'`，依次运行 `pnpm build`、`pnpm exec vite preview --host 127.0.0.1 --port 4173 --strictPort`。
4. 打开 `http://127.0.0.1:4173`，使用模拟登录；租户填 `local-demo`，项目填 `local-project`。生成建议、保存人工草稿，刷新后从历史记录重新打开。

同一测试环境也启用了工作项接口和创建权限，可在“工作项”区域创建标题，刷新后输入相同租户与项目并查看。该入口不要求调用 AI，测试环境仍使用模拟身份和临时数据库。

测试环境的 `local-user` 是租户管理员，可在“项目”区域创建新的项目标识（不要使用预置授权但未建目录的 `local-project`），并为同一测试租户中已存在的 `local-member` 配置权限，身份签发方填 `http://127.0.0.1:8080`。项目列表只显示当前用户拥有查看权的项目；项目授权需要先查询当前版本再保存，并可查看变更记录。真实环境的初始租户管理员和成员身份同步仍需单独落地。

跨中心协作通过项目邀请实现：项目管理员选择受邀人的身份、所属租户、明确权限和有效期，受邀人使用自己所属租户查看并接受邀请。接受后仅开放被邀请项目，撤销、到期或所属租户成员停用后拒绝后续访问；操作记录可查。系统不会自动发送通知。后端集成测试使用两个测试租户和签名测试令牌验证此流程。

联合验证环境的模拟登录页提供“项目管理员”和“跨中心受邀人”两个合成身份。在管理员标签页创建项目并邀请身份签发方 `http://127.0.0.1:8080`、账号 `local-guest`、所属租户 `local-guest-home`；在另一个独立浏览器标签页选择受邀人身份，以所属租户查看并接受邀请。可检查授权范围、进入项目、创建工作项以及管理员撤销后的拒绝。所有数据只在临时数据库中，不代表真实组织及真实身份联调完成。

测试账号也具有工作项更新权限，可以依次尝试开始处理、完成、重新打开及查看状态记录；创建项目后可把工作项分派给当前有项目查看权限的人员并查看分派记录。正式环境须通过项目成员授权或跨中心邀请赋予 `UPDATE_WORK_ITEM`。

人工需求管理通过 `devflow.modules.requirement.enabled=true` 和 `devflow.requirement.api.enabled=true` 单独启用，可创建、修改、查看需求及历史版本；不需要启用 AI 模块或配置模型。只启用需求 API 同样需要 OIDC 资源服务器、数据库授权及项目模块。自动化测试另行验证了 AI 未启用时的需求和工作项操作，浏览器联合演示仍使用本地模拟身份。

完成后分别用 Ctrl+C 停止各窗口；中断测试进程会显示非零退出码，属于手动结束。模拟身份进程每次启动都会重新生成测试密钥；不要用于正式身份服务。该验证连接真实应用和临时数据库，但模型与身份仍是模拟实现。

## 实际服务配置边界

模型服务由服务端配置 `devflow.model.enabled`、`devflow.model.endpoint`、`devflow.model.name`，凭据通过环境变量 `DEVFLOW_MODEL_API_KEY` 注入；客户端不能指定服务地址。默认要求 HTTPS，`devflow.model.allow-http` 仅供可信本地测试。不同 OpenAI 兼容服务可按需切换配置，是否兼容须分别联调确认；当前尚未接入真实密钥。

模型请求超时可配置 1 至 600 秒。运行超过 11 分钟仍处于生成中时，发起人可以检查并结束中断的运行，再主动新建运行；已结束的旧运行不会接受迟到结果。历史记录保留失败状态。

启用业务 API 需要资源服务器模式、数据库授权和相应业务模块。正式身份服务的 issuer、客户端、成员及项目授权同步仍待接入；演示账号不具备生产安全能力。前端身份配置在构建时由 `VITE_OIDC_AUTHORITY` 和 `VITE_OIDC_CLIENT_ID` 提供，生成正式构建前应重新设置为对应环境，不能沿用上述模拟地址。
