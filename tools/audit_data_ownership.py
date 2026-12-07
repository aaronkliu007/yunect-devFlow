#!/usr/bin/env python3
"""Inventory migration-owned tables and candidate cross-module SQL references.

Static triage only: dynamic SQL, views, runtime permissions, and schemas altered
outside the repository require separate inspection.
"""
from __future__ import annotations

import re
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CREATE = re.compile(r"\bCREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?`?([a-zA-Z_][\w]*)", re.I)
SQL_REF = re.compile(r"\b(?:FROM|JOIN|UPDATE|INTO|REFERENCES)\s+`?([a-zA-Z_][\w]*)", re.I)


def main() -> None:
    owners: dict[str, set[str]] = defaultdict(set)
    sources: dict[str, list[str]] = defaultdict(list)
    migrations = sorted(ROOT.glob("devflow-*-service/src/main/resources/db/migration/**/*.sql"))
    for path in migrations:
        module = path.relative_to(ROOT).parts[0]
        for match in CREATE.finditer(path.read_text(encoding="utf-8")):
            table = match.group(1).lower()
            owners[table].add(module)
            sources[table].append(path.relative_to(ROOT).as_posix())

    print("# 数据所有权静态盘点\n")
    print("由 tools/audit_data_ownership.py 生成；仅用于定位候选问题，不能证明运行时隔离或租户键完备。\n")
    print(f"扫描迁移脚本：{len(migrations)}；识别建表名称：{len(owners)}。\n")
    print("| 表 | 声明所属模块 | 建表脚本 |\n| --- | --- | --- |")
    for table in sorted(owners):
        print(f"| `{table}` | {', '.join(sorted(owners[table]))} | {', '.join('`'+x+'`' for x in sources[table])} |")

    candidates: set[tuple[str, str, str, str]] = set()
    for path in sorted(ROOT.glob("devflow-*-service/src/main/java/**/*.java")):
        module = path.relative_to(ROOT).parts[0]
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            for match in SQL_REF.finditer(line):
                table = match.group(1).lower()
                if table in owners and module not in owners[table]:
                    candidates.add((module, table, ', '.join(sorted(owners[table])), f"{path.relative_to(ROOT).as_posix()}:{number}"))
    print("\n## 跨模块 SQL 引用候选\n")
    print("仅按同一源码行关键词匹配，可能误报或漏报；须逐条核对所属及实际 SQL。\n")
    print("| 使用模块 | 引用表 | 建表模块 | 位置 |\n| --- | --- | --- | --- |")
    for module, table, owner, location in sorted(candidates):
        print(f"| {module} | `{table}` | {owner} | `{location}` |")
    if not candidates:
        print("| — | — | — | 未识别到候选；不等于不存在跨模块访问。 |")


if __name__ == "__main__":
    main()
