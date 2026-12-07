# 前端镜像与反向代理

此目录提供前端静态资源镜像，供本地联调和交付方案验证。它不包含后端、数据库或身份服务，也不代表已经通过试点或生产验收。

在 `devflow-web` 目录执行：

```sh
pnpm install --frozen-lockfile
# 构建前按目标环境设置 VITE_OIDC_AUTHORITY 和 VITE_OIDC_CLIENT_ID。
pnpm build
docker build -f deploy/Dockerfile -t devflow-web:<version> .
```

OIDC 配置在前端构建时写入静态文件，改变环境后需要重新构建。前端只使用公开客户端标识，不要把客户端密钥放进 Vite 变量。当前身份配置要求 HTTPS issuer；本地回环地址允许 HTTP。真实身份服务尚需单独联调。

仓库提供 `.github/workflows/frontend.yml`，在提交及合并请求时使用 Node 24、pnpm 10.11.0 和锁文件安装依赖，并运行前端构建和测试。该检查不生成正式环境制品，也不覆盖后端、真实 OIDC 或端到端验收；后端 CI 需要能够访问公司 Foundation 制品库的执行环境。

容器监听 8080。将容器接入与后端相同的 Docker 网络，并使后端能以 `devflow-api:8080` 解析；`/api/` 保持原路径转发，`/healthz` 仅检查前端 Nginx 进程，不能证明后端健康。静态资源路径不存在时返回 404，其他前端路径回退到 `index.html`。上传请求上限为 100 MiB，调整前需同时核对后端和外层网关限制。

此镜像不终止 TLS；对外发布时需配置可信的 HTTPS 网关和身份回调地址。基础镜像已固定摘要；全新环境依赖下载、真实身份、数据库迁移分权及恢复演练尚未完成，不能视为可复现的完整交付方案。
