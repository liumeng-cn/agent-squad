# 隔离验证入口

从仓库根目录执行。这里的脚本只服务本地验证与冒烟，不是正常开发或部署配置。

## V2 原生对话交互

先启动正式 v2 服务，确认当前配置为本地模型，再选择一个简单场景执行：

```sh
python3 tools/verification/verify_chat_interactions.py --scene master
python3 tools/verification/verify_chat_interactions.py --scene tool
python3 tools/verification/verify_chat_interactions.py --scene subagent
python3 tools/verification/verify_chat_interactions.py --scene stop
```

脚本直接调用正式提交、历史与停止接口，不建立替代 Agent；测试会话保留在原生存储中。

## 网关认证冒烟

```sh
SQUAD_AUTH_TEST_URL=http://127.0.0.1:18081 SQUAD_USER_TEST_URL=http://127.0.0.1:18083 python3 tools/verification/auth_smoke.py
```
