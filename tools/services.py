#!/usr/bin/env python3
"""管理本地服务，支持显式重建开发库聊天表。"""
import argparse
import os
import re
from pathlib import Path
import shlex
import signal
import socket
import subprocess
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / os.environ.get('SQUAD_STATE_DIR', '.local/auth')
SERVICES = [('app-admin', 18083, 'apps/app-admin'), ('app-runtime', 18082, 'apps/app-runtime'), ('app-worker', 18084, 'apps/app-worker'), ('app-vehicle-mcp', 18085, 'apps/app-vehicle-mcp'), ('app-gateway', 18081, 'apps/app-gateway'), ('web', 5173, None)]

def run(args, **kwargs):
    return subprocess.run(args, cwd=ROOT, check=True, **kwargs)

def config():
    # 应用参数统一由各服务 application.yml 提供，此处只准备运行日志目录并加载 .local/.env。
    STATE.mkdir(parents=True, exist_ok=True)
    env = dict(os.environ)
    env_file = ROOT / '.local/.env'
    if env_file.exists():
        for raw_line in env_file.read_text(encoding='utf-8').splitlines():
            line = raw_line.strip()
            if not line or line.startswith('#') or '=' not in line:
                continue
            key, value = line.split('=', 1)
            key = key.strip()
            value = value.strip()
            if len(value) >= 2 and ((value[0] == '"' and value[-1] == '"') or (value[0] == "'" and value[-1] == "'")):
                value = value[1:-1]
            if key:
                env.setdefault(key, value)
    # 复用现有网关本地 Redis 凭据，只传给子进程，不在新增配置中重复提交凭据。
    gateway_config = ROOT / 'server/apps/app-gateway/src/main/resources/application.yml'
    text = gateway_config.read_text()
    redis_block = text.split('  data:', 1)[1].split('  cloud:', 1)[0]
    match = re.search(r"password:\s*['\"]?([^'\"\n]+)", redis_block)
    if match and 'SQUAD_REDIS_PASSWORD' not in env:
        env['SQUAD_REDIS_PASSWORD'] = match.group(1).strip()
    return env

def health_path(module):
    """Servlet 应用的健康检查跟随工程路径，网关健康检查仍由根路径暴露。"""
    if module not in ['apps/app-admin', 'apps/app-runtime', 'apps/app-worker']:
        return '/actuator/health'
    source = ROOT / 'server' / module / 'src/main/resources/application.yml'
    match = re.search(r'^    context-path:\s*([^#\n]+)', source.read_text(), re.MULTILINE)
    if not match:
        raise RuntimeError(f'{module} 缺少 server.servlet.context-path 配置')
    prefix = match.group(1).strip().strip("\"'").rstrip('/')
    return prefix + '/actuator/health'

def listening(port):
    with socket.socket() as sock:
        return sock.connect_ex(('127.0.0.1', port)) == 0

def dependencies():
    for name, port in [('PostgreSQL', 15432), ('Redis', 16379)]:
        if not listening(port):
            raise RuntimeError(f'{name} 未就绪（127.0.0.1:{port}），请先启动现有依赖')

def owned(name):
    path = STATE / f'{name}.pid'
    if not path.exists(): return None
    pid = int(path.read_text())
    try:
        cmd = subprocess.check_output(['ps', '-p', str(pid), '-o', 'stat=,command='], text=True).strip()
    except subprocess.CalledProcessError:
        path.unlink(missing_ok=True)
        return None
    if not cmd or cmd.split()[0].startswith('Z') or '<defunct>' in cmd:
        path.unlink(missing_ok=True)
        return None
    module = next(item[2] for item in SERVICES if item[0] == name)
    marker = str(ROOT / 'web/workbench/node_modules/vite/bin/vite.js') if name == 'web' else str(ROOT / 'server' / module / 'target' / f'{name}-0.1.0-SNAPSHOT.jar')
    if marker not in cmd:
        raise RuntimeError(f'{name} PID 已被其他进程使用，不执行停止')
    return pid

def stop():
    for name, _, _ in reversed(SERVICES):
        pid = owned(name)
        if pid:
            os.killpg(pid, signal.SIGTERM)
            for _ in range(100):
                state = subprocess.run(['ps', '-p', str(pid), '-o', 'stat='], capture_output=True, text=True)
                if state.returncode != 0 or not state.stdout.strip() or state.stdout.strip().startswith('Z'):
                    (STATE / f'{name}.pid').unlink(missing_ok=True)
                    break
                time.sleep(.1)
            else: raise RuntimeError(f'{name} 未退出，请查看日志；未强制终止')
            print(f'已停止 {name}')

def tail_backend_logs():
    """启动完成后在 iTerm2 新窗口持续查看后端日志。"""
    if sys.platform != 'darwin':
        return
    logs = [str((STATE / f'{name}.log').resolve()) for name, _, module in SERVICES if module]
    command = shlex.join(['tail', '-n', '100', '-F', *logs])
    script = '''on run argv
    tell application "iTerm2"
        activate
        set logWindow to (create window with default profile)
        tell current session of logWindow
            write text (item 1 of argv)
        end tell
    end tell
end run'''
    try:
        subprocess.run(['osascript', '-e', script, command], check=True, capture_output=True, text=True, timeout=15)
    except (OSError, subprocess.SubprocessError):
        print(f'无法自动打开 iTerm2，后端已启动，可手动执行：{command}', file=sys.stderr)

def start(skip_build):
    env = config()
    dependencies()
    for name, port, _ in SERVICES:
        if listening(port) and not owned(name):
            raise RuntimeError(f'端口 {port} 已由未知进程占用，未启动 {name}')
    if not skip_build:
        run(['mvn', '-f', 'server/pom.xml', '-B', '-ntp', '-Daether.syncContext.named.factory=noop', '-Dmaven.test.skip=true', 'package'], env=env)
    started = []
    try:
        for name, port, module in SERVICES:
            if owned(name):
                print(f'{name} 已启动'); continue
            if module:
                jar = ROOT / 'server' / module / 'target' / f'{name}-0.1.0-SNAPSHOT.jar'
                args = ['java', '-jar', str(jar)]
                cwd = ROOT
            else:
                if not (ROOT / 'web/workbench/node_modules').exists():
                    run(['npm', '--prefix', 'web/workbench', 'ci'])
                args = ['node', str(ROOT / 'web/workbench/node_modules/vite/bin/vite.js'), '--host', '127.0.0.1', '--strictPort', '--port', str(port)]
                cwd = ROOT / 'web/workbench'
            with open(STATE / f'{name}.log', 'ab') as log:
                proc = subprocess.Popen(args, cwd=cwd, env=env, stdin=subprocess.DEVNULL, stdout=log, stderr=log, start_new_session=True)
            (STATE / f'{name}.pid').write_text(str(proc.pid)); started.append((name, proc))
            path = '/' if name == 'web' else health_path(module)
            url = f'http://127.0.0.1:{port}' + path
            for _ in range(120):
                if proc.poll() is not None: raise RuntimeError(f'{name} 启动失败，日志：{STATE / (name + ".log")}')
                try:
                    with urllib.request.urlopen(url, timeout=1) as response:
                        if response.status == 200: break
                except Exception: time.sleep(.5)
            else: raise RuntimeError(f'{name} 健康检查超时，日志：{STATE / (name + ".log")}')
            print(f'{name} 就绪：{url}')
    except BaseException:
        for name, proc in reversed(started):
            if proc.poll() is None:
                os.killpg(proc.pid, signal.SIGTERM)
                try: proc.wait(timeout=15)
                except subprocess.TimeoutExpired: continue
            (STATE / f'{name}.pid').unlink(missing_ok=True)
        raise
    print(f'访问 http://127.0.0.1:{SERVICES[-1][1]}/login；测试验证码 8888')
    tail_backend_logs()

def init_db():
    config()
    dependencies()
    sql = ROOT / 'deploy/db/init.sql'
    with sql.open('rb') as data:
        run(['docker', 'exec', '-i', 'squad-postgres', 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'squad', '-d', 'agent_squad'], stdin=data)


def rebuild_db():
    """清空旧 Schema（squad_user / squad_chat / squad）并按最新全量 deploy/db/init.sql 重建开发库。"""
    config()
    dependencies()
    sql = ROOT / 'deploy/db/init.sql'
    drops = '''DROP SCHEMA IF EXISTS squad_user CASCADE;
DROP SCHEMA IF EXISTS squad_chat CASCADE;
DROP SCHEMA IF EXISTS squad CASCADE;
'''
    run(['docker', 'exec', '-i', 'squad-postgres', 'psql', '-X', '-v', 'ON_ERROR_STOP=1',
         '--single-transaction', '-U', 'squad', '-d', 'agent_squad'],
        input=drops + sql.read_text(encoding='utf-8'), text=True)

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['start', 'stop', 'restart', 'status', 'init-db', 'rebuild-db'])
    parser.add_argument('--skip-build', action='store_true')
    args = parser.parse_args()
    try:
        if args.action in ['stop', 'restart']: stop()
        if args.action in ['start', 'restart']: start(args.skip_build)
        if args.action == 'init-db': init_db()
        elif args.action == 'rebuild-db': rebuild_db()
        if args.action == 'status':
            for name, port, _ in SERVICES: print(f'{name}: PID={owned(name) or "未启动"}, 端口={"监听" if listening(port) else "关闭"}')
    except (RuntimeError, subprocess.CalledProcessError) as error:
        print(str(error), file=sys.stderr); sys.exit(1)
