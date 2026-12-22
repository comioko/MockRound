# MockRound

面向计算机类学生的模拟面试与答题评估系统。学生端和管理端共用一个 Vue 3 应用，Java 21 后端按业务模块组织。

## 本地启动

需要 Java 21、Maven 3.9、Node.js 22.12 或更高的 22.x 版本、npm、Docker Compose v2 及以上版本。macOS 和 Linux 在仓库根目录执行以下命令即可启动。

```sh
./scripts/dev.sh
```

脚本首次运行会创建权限为 600 的 `.env`，启动 MySQL 和 Redis，安装前端依赖，编译并启动后端和 Vite。首次安装需要联网。后端日志在 `.run/backend.log`。

- 访问 [学生端](http://127.0.0.1:5173/) 即可注册学生账号。
- 访问 [管理端](http://127.0.0.1:5173/admin) 使用账号 `admin`，首次密码见本机 `.env` 的 `ADMIN_PASSWORD`。已有数据库不会随配置文件改写账号密码。
- [Knife4j 接口文档](http://127.0.0.1:8088/doc.html) 和 [健康检查](http://127.0.0.1:8088/api/health) 默认使用端口 8088。
- 演示库包含 7 个分类、20 个知识点、40 道自编样题和 120 份示例回答。每批只导入一次。若需要空白题库，可在首次启动前执行 `./scripts/init-env.sh`，并在 `.env` 将 `MOCKROUND_SEED_EXAMPLES` 改为 `false`。此开关不会删除已有记录。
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

## 验证

```sh
(cd backend && mvn test)
(cd frontend && npm run build && npm run format:check)
```

启动数据库后，运行 `(cd backend && MOCKROUND_IT=true mvn test)` 执行数据库与 Redis 集成测试。通过 `MOCKROUND_LIVE_AI=true` 显式开启真实模型测试。

在开发服务启动、已安装 Chrome 的情况下，使用 `(cd frontend && npm run test:e2e)` 运行浏览器测试。可通过 `MOCKROUND_TEST_ADMIN_PASSWORD` 为管理端测试提供本地测试密码。学生端测试会在目标环境中创建以 `e2e_` 开头的临时账号，建议使用独立测试数据库。
