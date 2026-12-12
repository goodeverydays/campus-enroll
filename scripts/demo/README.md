# 本地课程演示

只用于一次性本地数据库。本演示用合成姓名和 DEMO 学号，初始名单为 01 班 24 人、02 班 12 人。正常 Compose 启动不启用注册演示或导入名册。

先按主 README 配置本地 `.env`，宿主端口保持回环绑定。隔离 Compose 项目名和端口应与其他运行的栈分开。使用 Python 3.10+ 和 bcrypt，在仓库根目录运行：

```bash
docker compose -f compose.yaml -f scripts/demo/compose.registration.yaml up -d --build
python3 scripts/demo/seed.py --disposable-local --output /tmp/campus-coursework-accounts.json
```

等待后端健康、Flyway 迁移结束后再执行初始化。重复使用同一凭据文件和未改动的名单不会重复插入。凭据文件权限为 0600，只留在本机，账号密码及邀请码运行时随机生成。

- 学生入口 `/register`，使用 DEMO000、输出中的 `invite`、自选用户名及 `student` 密码。
- 教师入口 `/teacher`，用 video-teach-a 或 video-teach-b，密码来自 `teacher1`、`teacher2`。
- 管理员入口 `/admin`，用 video-admin，密码来自 `admin`。
- 找到“数据库系统实践”，选择 02 班即可查看课表。系统会正常处理录制期间的选课和退课。
