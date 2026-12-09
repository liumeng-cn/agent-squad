# 根因复现证据

对应 [功能缺陷根因排查存档](../../../2026-11-28-功能缺陷根因排查存档.md)。

| 文件 | 内容 |
| --- | --- |
| `probes.jsh` | 真实 Mapper/XML 参数错误及归档 BoundSql，不执行 SQL |
| `mapper-and-unarchive-probe.log` | 上述探针输出 |
| `projection.jsh` | SDK 内存日志和当前转换器中断回放，不调用模型或实际数据库 |
| `projection-probe.log` | 正文覆盖、日志保留、终态时间变化的输出 |
| `interrupted-journal-summary.json` | 原会话已提交链脱敏摘要，不含原始正文或思考 |
| `mcp-constraint-evaluation.json` | 只读 SELECT 对旧约束和 baseline 分支的求值 |
| `provenance.json` | 源码指纹及相关 class、SDK 一致性核对 |

## 运行离线探针

从项目根目录执行，要求保留上一轮 Maven 测试的 ChatProjectionTest 报告和本地依赖：

```bash
python3 - <<'PY'
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

report = Path('server/v2-server/target/surefire-reports/TEST-com.agentsquad.squad.v2.ChatProjectionTest.xml')
properties = ET.parse(report).getroot().find('properties')
classpath = next(item.get('value') for item in properties if item.get('name') == 'java.class.path')
directory = Path('docs/testing/evidence/2026-11-28/root-cause')
for name in ('probes.jsh', 'projection.jsh'):
    subprocess.run(['jshell', '--class-path', classpath, '--feedback', 'silent', str(directory / name)], check=True)
PY
```

JShell 单个片段异常不一定导致非零退出，必须核对输出。预期复现：两次 `Parameter 'items' not found`，null 更新不含 archived_at，`keepsOriginalText=false`、`isInterruptNotice=true`，cancelled 事件再次改变 finishedAt。

脚本用于证明当前缺陷，不是修复后的通过测试，也不替代事务、数据库迁移与浏览器回归。
