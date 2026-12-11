# DevFlow 独立开发验证包

本包由本地源码构建，前端启用本地登录；不包含数据库、账号、凭据或 msgFlow。
`manifest.json` 列出产物的 SHA-256 和构建时 Git 状态。它不证明构建期间源码未变化。
使用 `python verify-validation-bundle.py` 核对清单中的文件；校验不检查额外文件，也不能验证清单来源或防止清单与文件一起被篡改。
此包仅用于开发验证；构建跳过后端测试，未验证真实部署，pilot/prod 启动保护仍生效。
数据库迁移与隔离配置见 `docs/database-migration.md`，备份恢复见 `deploy/mysql-recovery.md`；HTTPS 和实际环境仍须另行准备和验收。
在本目录可分别使用 `docker build -f deploy/backend.Dockerfile .` 和 `docker build -f deploy/frontend.Dockerfile .` 构建镜像。
本地一次性验证可执行 `docker compose -p devflow-validation -f deploy/compose.validation.yml up -d --build`，并通过 `docker compose -p devflow-validation -f deploy/compose.validation.yml logs -f devflow-api` 等待迁移完成。
在交互式终端依次执行 `docker compose -p devflow-validation -f deploy/compose.validation.yml exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-account` 和同一命令末尾改为 `--devflow-bootstrap-tenant`，按提示创建账号与租户；使用 `docker compose -p devflow-validation -f deploy/compose.validation.yml port web 8080` 查询本机访问端口。
使用 `docker compose -p devflow-validation -f deploy/compose.validation.yml down` 停止本次验证，临时数据库数据会消失。该配置含固定测试密码，仅绑定本机端口，禁止用于真实数据。
