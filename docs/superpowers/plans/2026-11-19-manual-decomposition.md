# Manual Requirement Decomposition — Implementation Plan

**Goal:** Let an authorized project member confirm hand-written tasks for a specific requirement version without AI, with per-task recovery and no duplicate creation after retries.

**Architecture:** The composition layer calls only the published requirement and work-item ports. Each task has a client-generated stable UUID. Create and link are separate module operations, so the response must distinguish fully linked from created-but-not-linked; retries inspect the existing link before any write and must not overwrite a different link. Do not claim cross-module atomicity.

**Scope and checks:** Verify project access and referenced requirement version. Require task creation and update permissions through existing ports. Never trust a client-provided actor; bound batch size, reject duplicate IDs, and do not silently expose foreign project/actor data. Check behavior for response loss, link success followed by retry, differing links, missing requirement, stale task version, permission revocation and partial failure. UI keeps request IDs, candidate text and incomplete outcomes when the network or authorization fails, supports explicit review, and never calls AI. Check the current requirement version through its public port before the batch and after each linked item. If the version changes or the post-check is unavailable, stop remaining items and report explicit outcomes. These checks and subsequent writes cross module boundaries; a change after the final check or during a write remains possible and must be disclosed rather than presented as atomic.

**List refresh:** A request, including one with an uncertain outcome, marks only a previously loaded matching project list as potentially stale. The user explicitly reloads it, preserving existing drafts and avoiding unexpected changes to filters or pagination.

**Test sequence:** Write focused failing unit and integration tests first; implement bounded orchestration and endpoint; test real MySQL and authentication/authorization; add UI tests for preview, retry and preserved drafts; run relevant complete checks and visual inspection when the browser is available. Do not claim the complete business flow until all pieces pass.

**刷新恢复补充：** 在发送分解请求前，将需求版本、任务编号和标题保存在当前浏览器会话；按身份发行方、主体、组织、项目及需求隔离。重新进入时必须先由项目目录完成访问授权，再恢复该需求的本地请求；版本已变化时仅允许复制结果并人工核对。全部成功或用户明确结束后删除该会话草稿；存储不可用时提示。异步响应不能写入切换后的身份或范围。使用前端交互测试覆盖刷新、不同账号和项目、版本变化、存储不可用与迟到响应，并构建及检查桌面布局。跨设备、关闭会话及服务端跨模块原子性不在本次范围。

**当前验证：** 使用模拟请求验证刷新恢复、同编号重试、身份及项目隔离、需求版本变化、存储不可用和迟到响应；需求工作区相关交互测试及前端构建通过。以合成数据检查了 1366 与 1920 宽度，已隐藏提交后的重复输入区。正式身份服务和实际用户环境尚未验证。

**版本复核补充：** 批次内每个后续任务创建前重新通过需求公开接口检查版本；前一项创建失败、关联失败或关联冲突也不会绕过检查。版本变化或暂时不可核验时保留已有逐项结果并停止后续写入；权限撤销直接拒绝请求。此检查与工作项写入仍是独立模块操作，不保证检查和写入之间的原子性。

**权限重试验证：** 临时 MySQL 与模拟身份的真实 HTTP 流程确认：一批分解成功后，即使请求编号和内容未变，撤销工作项创建权限后的重试仍返回禁止访问。恢复授权后原有业务流程继续；不代表生产身份平台已验证。

**关联冲突分类：** 工作项关联过程报告版本或状态冲突时，逐项返回关联冲突，提示核对现有工作项；暂时不可用等其他异常仍返回关联待重试。已有关系不会被本流程覆盖；检查与写入跨模块，仍不具备原子性。本次覆盖编排单元测试及页面核对交互，未新增真实并发集成验证。

**并发验证补充：** 在临时 MySQL 上使用真实工作项服务，控制任务创建与关联之间的时序，由另一线程先写入不同需求关联；分解返回关联冲突，原关联及其唯一历史保留，同编号重试也不覆盖。该测试的需求读取使用模拟端口，不能证明跨模块检查和写入原子化。
# 完成后的任务入口

手工分解的所有任务确认创建并关联后，可从结果中的任务标题直接打开工作项；服务端支持业务编号时显示 TASK 编号。任何任务仍需核对时保留现有恢复和重试流程。打开任务沿用工作项详情的项目权限和未保存内容检查。
