# MockRound

面向计算机类学生的模拟面试与答题评估系统。学生端和管理端共用一个 Vue 3 应用，Java 21 后端按业务模块组织。

正式技术模拟默认使用 AI 动态出题，可切换为题库抽题；辅导模式保留固定题库。根据方向、难度和确认的考点，在开始前生成本场题目、参考要点及评分依据并保存为面试快照，刷新和补评不会重新出题。生成失败或引用不符合约束时逐题使用固定备用题，报告标明实际来源。公共题库仍为 104 题，动态题不会自动发布。

正式模拟支持项目经历的连续追问：在面试准备中勾选“加入项目经历提问”，填写经历并设置每题追问上限（0–2 次）。面试官结合本轮及此前已确认的项目回答决定追问或转题；回答充分、跳过或达到上限时进入技术题。项目问答和追问引用单列在报告中，不计入技术分；模型不可用时保留回答并继续技术题。刷新可恢复当前轮次，旧项目记录仍可回看。

## 本地启动

需要 Java 21、Maven 3.9、Node.js 22.12 或更高的 22.x 版本、npm、Docker Compose v2 及以上版本。macOS 和 Linux 在仓库根目录执行以下命令即可启动。

```sh
./scripts/dev.sh
```

脚本首次运行会创建权限为 600 的 `.env`，启动 MySQL 和 Redis，安装前端依赖，编译并启动后端和 Vite。首次安装需要联网。后端日志在 `.run/backend.log`。

- 访问 [学生端](http://127.0.0.1:5173/) 即可注册学生账号。
- 访问 [管理端](http://127.0.0.1:5173/admin) 使用账号 `admin`，首次密码见本机 `.env` 的 `ADMIN_PASSWORD`。已有数据库不会随配置文件改写账号密码。
- [Knife4j 接口文档](http://127.0.0.1:8088/doc.html) 和 [健康检查](http://127.0.0.1:8088/api/health) 默认使用端口 8088。
- 演示库包含 14 个分类、52 个知识点、104 道自编样题和 312 份示例回答，覆盖 Java 后端、前端开发、数据库开发与软件测试。每批只导入一次。若需要空白题库，可在首次启动前执行 `./scripts/init-env.sh`，并在 `.env` 将 `MOCKROUND_SEED_EXAMPLES` 改为 `false`。此开关不会删除已有记录。
- MySQL 与 Redis 默认仅绑定本机 3316、6392 端口。数据库结构由 Flyway 管理。
- 按 Ctrl+C 停止本次脚本启动的前后端。使用 `docker compose stop` 可停数据库并保留数据卷。

## 模型配置

将密钥放在本地环境变量、未跟踪的 `.env` 或用户目录 `~/.config/mockround/services.properties`，修改后重启后端。用户目录文件优先于项目内的 `.env`。请保护文件权限，勿提交真实凭据。

| 配置项 | 用途 |
| --- | --- |
| `MOCKROUND_LLM_API_KEY` | 文本模型凭据 |
| `MOCKROUND_LLM_BASE_URL` | 兼容 Chat Completions 的服务域名，由后端拼接路径 |
| `MOCKROUND_LLM_MODEL` | 该服务提供的文本模型名称 |
| `MOCKROUND_SPEECH_API_KEY` | 千问语音服务密钥，需与区域一致 |
| `MOCKROUND_SPEECH_BASE_URL` | 千问接入域名，默认为北京地域 |

未配置密钥时可以注册、自测、手工编题和使用文字面试。未获得模型评价的回答会保留，补充配置后可重试。真实模型调用会向第三方发送所需内容，可能产生费用。内置题目和试评样例用于开发演示，正式教学使用前需另行审核。

## 题库资源

`backend/src/main/resources/questions.json` 与 `questions-extension.json` 保留原有 40 题。新增的 `questions-backend.json`、`questions-frontend.json`、`questions-database-testing.json` 共 64 题，每个考点包含两个同难度场景，并附参考要点、误区、追问、澄清与三类口语回答样例。来源链接用于核对技术结论，`inspiration` 记录社区选题参考或补充依据；题目与摘要均为自编，不能作为原站真题或面试频率统计。

新增题由 `CuratedBank` 按分类名称解析 ID，作为独立批次在事务中导入，保留已有题目、版本与练习记录；再次启动跳过已完成批次。已导入后编辑资源文件不会覆盖数据库，内容修订应通过管理端的新版本审核或新增明确的导入批次完成。示例回答是编写者标注的开发材料，尚未经过独立盲评，不代表模型评分准确率；同难度变体也未自动用于学习进步判断。

## 动态面试范围

除了原有四个方向，动态技术面试支持 Python 开发、Go 开发和 C++ 开发。`interview-guides.json` 为三个新方向各提供三个经资料核对的基础考点及备用场景，并复用适用的网络、操作系统、数据库知识。目录中的动态考点数量与专项题库题量分开显示；未覆盖的考点或难度不自动补成其他题。

生成时按考点选择本地资料摘要，模型引用只能来自提供的片段；运行时不抓取任意网页。参考答案和评分标准仍是 AI 生成参考，格式与片段校验不等于独立技术审核。岗位描述仅用于当次出题，不单独持久化；技术出题不使用项目原文，项目连续追问保留原有快照清理机制。新题快照随面试删除，不进入公共学习记录。

## 验证

```sh
(cd backend && mvn test)
(cd frontend && npm run build && npm run format:check)
```

启动数据库后，运行 `(cd backend && MOCKROUND_IT=true mvn test)` 执行数据库与 Redis 集成测试。通过 `MOCKROUND_LIVE_AI=true` 显式开启真实模型测试。

在开发服务启动、已安装 Chrome 的情况下，使用 `(cd frontend && npm run test:e2e)` 运行浏览器测试。可通过 `MOCKROUND_TEST_ADMIN_PASSWORD` 为管理端测试提供本地测试密码。学生端测试会在目标环境中创建以 `e2e_` 开头的临时账号，建议使用独立测试数据库。

### 可选的浏览器联调

在已启动的独立环境中执行。测试使用内置演示题和新注册的学生账号。若测试站点不在默认端口，请设置 `MOCKROUND_WEB_ORIGIN`。

- 关闭模型的后端可在 JVM 启动时传入 `-Dmockround.llm.key= -Dmockround.speech.key=`。运行 `(cd frontend && MOCKROUND_TEST_OFFLINE=true npm run test:e2e)`，验证待评价、预设追问、快照清理等流程。此测试开关只选择用例，不会修改服务端配置。
- 已配置文本模型时，运行 `(cd frontend && MOCKROUND_TEST_LIVE=true npm run test:e2e -- live-training.spec.ts)`。用例会发送虚构岗位及项目、测试回答，检查组卷顺序、初答与补答评分、项目点评原文。请求可能计费，外部服务超时或评分变化可能影响测试结果。
- 单独检查项目连续追问时，运行 `(cd backend && MOCKROUND_LIVE_PROJECT=true mvn -Dtest=LiveProjectDialogueTest test)`。仅发送两轮虚构项目回答，验证两次真实模型追问及原话来源；需要已有数据库和文本模型配置，可能计费。普通测试默认跳过它。此用例验证单次联通与格式，不替代追问质量的人工评测。
- 检查动态出题时，运行 `(cd backend && MOCKROUND_LIVE_DYNAMIC=true mvn -Dtest=LiveDynamicInterviewTest test)`。共三次模型请求：两道 Python 题、默认五道 Go 题，以及一份合成回答的评价；验证题目快照、引用、刷新与报告。测试事务回滚，不向公共题库发布题目。此项可能计费，只验证单次链路与格式，不证明出题或评分准确率。
- 已配置语音服务时，另行设置 `MOCKROUND_SYNTHETIC_WAV` 为合成中文音频的绝对路径。选择 10 秒内含“软件测试”的 PCM WAV 文件。运行 `(cd frontend && MOCKROUND_TEST_LIVE=true npm run test:e2e -- live-voice.spec.ts)`，Chrome 使用该文件模拟麦克风，检查播报、转写、修订和报告。
- 如需保存真实联调截图，可设置 `MOCKROUND_CAPTURE_DIR` 指向仓库外的本地目录。浏览器测试默认跳过需要实际调用第三方模型的用例。
