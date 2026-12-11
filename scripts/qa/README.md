# 模拟教务登录

此工具仅供独立 QA 环境。它绑定回环地址，需要显式 `--qa` 启动，使用固定合成学号 `QA-SSO-001`。给模拟器和 QA Auth 注入相同的随机 `LEGACY_SYSTEM_API_KEY`，给模拟器另行注入随机 `QA_ACADEMIC_PASSWORD`。两者都至少 24 字节。请求顺序为学籍同步、票据签发、浏览器跳至现有 `/sso` 兑换。应用默认启动命令与生产配置不包含此工具。

```sh
python3 scripts/qa/mock-academic.py --qa --port 25490 \
  --student http://127.0.0.1:25482 --auth http://127.0.0.1:25481 \
  --frontend http://127.0.0.1:25473
```

学籍服务和 Auth 的内部接口接到隔离网络。真实教务接入时，由真实登录及学籍服务调用现有的 `PUT /internal/v1/students/legacy/{id}` 与 `POST /internal/v1/auth/sso-tickets`，使用独立环境密钥，并将浏览器重定向到真实前端 `/sso`。真实教务目前不存在。
