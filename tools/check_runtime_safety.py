#!/usr/bin/env python3
"""检查正式代码的进程退出入口及直接 JDBC 访问。"""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[1]
# MyBatis 类型处理器的方法签名必须引用 java.sql 类型，仅对这一个文件豁免 import 规则
JDBC_TYPE_HANDLER = 'server/domains/domain-shared/src/main/java/com/agentsquad/squad/v2/config/JsonbTypeHandler.java'
JDBC_IMPORT_PATTERN = r'import\s+java\.sql\.'
violations = []
for path in (root / 'server').rglob('src/main/java/**/*.java'):
    source = path.read_text()
    relative = path.relative_to(root).as_posix()
    for pattern in (r'\.halt\s*\(', r'after-inflight-exit',
                    JDBC_IMPORT_PATTERN, r'JdbcTemplate', r'NamedParameterJdbcTemplate',
                    r'DriverManager', r'\.(?:prepareStatement|createStatement)\s*\('):
        if relative == JDBC_TYPE_HANDLER and pattern == JDBC_IMPORT_PATTERN:
            continue
        if re.search(pattern, source):
            violations.append(relative)
            break
if violations:
    print('正式源码包含禁止的进程退出或直接JDBC入口：' + ', '.join(violations), file=sys.stderr)
    sys.exit(1)
print('运行安全检查通过：正式Java源码无进程退出故障入口和直接JDBC访问')
