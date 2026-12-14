#!/usr/bin/env bash
# 分布式 Turn 租约故障复现
#
# 只操作新建的 repro-* 测试会话，不删除、不重建、不清空任何既有数据；
# 凭据从 .local/.env 读取，不写入脚本。用法：
#   bash tools/repro_turn_lease.sh prepare    登录并建测试会话
#   bash tools/repro_turn_lease.sh conflict   并发提交，复现准入冲突
#   bash tools/repro_turn_lease.sh crash     注入崩溃残留租约，复现占用拒绝
#   bash tools/repro_turn_lease.sh expire    租约过期，复现接管自愈
#   bash tools/repro_turn_lease.sh status    查看 PG 账本与 Redis 快路径
#   bash tools/repro_turn_lease.sh cleanup   收敛测试租约与快路径键
#   bash tools/repro_turn_lease.sh all       按 prepare → conflict → crash → expire → cleanup 串跑

set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
set -a
. "$ROOT/.local/.env"
set +a

GW="http://127.0.0.1:18081"
COOKIE="/tmp/squad-lease-repro.cookie"
STATE="/tmp/squad-lease-repro.state"
CSRF=""
CONV_ID=""
SESSION_ID=""
FENCE=""

pg() { docker exec squad-postgres psql -U squad -d agent_squad -At -c "$1"; }
rd() { docker exec squad-redis redis-cli -a "$SQUAD_REDIS_PASSWORD" --no-auth-warning "$@"; }
save_state() {
  cat > "$STATE" <<EOF
CSRF=$CSRF
CONV_ID=$CONV_ID
SESSION_ID=$SESSION_ID
FENCE=$FENCE
EOF
}
load_state() {
  if [[ ! -f "$STATE" ]]; then echo "请先执行 prepare"; exit 1; fi
  . "$STATE"
}
post() {
  curl -s -b "$COOKIE" -X POST "$GW/v2-server/api/v2/chat/messages" \
    -H 'Content-Type: application/json' -H "X-CSRF-Token: $CSRF" -d "$1"
}
json_field() { python3 -c "import json,sys; d=json.load(sys.stdin); print(d.get('$1') or '')"; }

prepare() {
  local login
  login=$(curl -s -c "$COOKIE" -X POST "$GW/gateway/api/v2/auth/login" \
    -H 'Content-Type: application/json' \
    -d '{"phone":"13909733249","verificationCode":"8888"}')
  CSRF=$(echo "$login" | python3 -c "import json,sys; print(json.load(sys.stdin)['data']['csrfToken'])")
  CONV_ID="repro-$(date +%Y%m%d%H%M%S)"
  local body receipt
  body=$(printf '{"convId":"%s","interactionId":"%s","message":"%s"}' "$CONV_ID" "base-$(date +%s)" "基线消息，建立测试会话")
  receipt=$(post "$body")
  echo "基线发送：$receipt"
  SESSION_ID=$(echo "$receipt" | python3 -c "import json,sys; print(json.load(sys.stdin)['data']['sessionId'])")
  save_state
  echo "convId=$CONV_ID"
  echo "sessionId=$SESSION_ID"
  echo "已写入状态文件 $STATE"
}

status() {
  load_state
  echo "== PG 账本（squad_chat.sq_turn_lease）=="
  pg "SELECT id||' | '||turn_id||' | '||fence_token||' | '||instance_id||' | '||status||' | '||lease_until||' | v'||version FROM squad_chat.sq_turn_lease WHERE session_id='$SESSION_ID' ORDER BY id;"
  echo "== Redis 快路径 =="
  echo -n "TTL: "; rd TTL "squad:v2:lease:$SESSION_ID"
  echo -n "VAL: "; rd GET "squad:v2:lease:$SESSION_ID"
}

conflict() {
  load_state
  # 从「无活跃租约」起步，才能干净地观察两个请求对部分唯一索引的竞争；
  # 若上一轮次仍在 ACTIVE，必须先收敛，否则两个请求都会被占用态挡住。
  pg "UPDATE squad_chat.sq_turn_lease SET status='EXPIRED', version=version+1, last_update_time=CURRENT_TIMESTAMP WHERE session_id='$SESSION_ID' AND status='ACTIVE';" > /dev/null
  rd DEL "squad:v2:lease:$SESSION_ID" > /dev/null
  local stamp a b body_a body_b
  stamp=$(date +%s)
  a="conflict-a-$stamp"; b="conflict-b-$stamp"
  body_a=$(printf '{"convId":"%s","interactionId":"%s","message":"%s"}' "$CONV_ID" "$a" "并发请求 A")
  body_b=$(printf '{"convId":"%s","interactionId":"%s","message":"%s"}' "$CONV_ID" "$b" "并发请求 B")
  post "$body_a" > /tmp/squad-repro-a.json &
  post "$body_b" > /tmp/squad-repro-b.json &
  wait
  echo "== 同一会话并发提交结果 =="
  echo "A: $(cat /tmp/squad-repro-a.json)"
  echo "B: $(cat /tmp/squad-repro-b.json)"
  echo "（预期：一个 code=0 且 disposition=NEW_TURN，另一个 code=409）"
  status
}

crash() {
  load_state
  # 收敛基线自身残留租约，腾出 ACTIVE 唯一索引位置（只更新状态，不删行）
  pg "UPDATE squad_chat.sq_turn_lease SET status='EXPIRED', version=version+1, last_update_time=CURRENT_TIMESTAMP WHERE session_id='$SESSION_ID' AND status='ACTIVE';" > /dev/null
  FENCE="repro-crashed-fence-$(date +%s)"
  pg "INSERT INTO squad_chat.sq_turn_lease (session_id,conv_id,turn_id,fence_token,instance_id,status,lease_until,heartbeat_at,version,creator_id,creator_name,last_updater_id,last_updater_name) VALUES ('$SESSION_ID','$CONV_ID','repro-stale-turn','$FENCE','crashed-instance-A','ACTIVE',CURRENT_TIMESTAMP + INTERVAL '10 minutes',CURRENT_TIMESTAMP,0,100000,'user_100000',100000,'user_100000');" > /dev/null
  rd SET "squad:v2:lease:$SESSION_ID" "$FENCE" EX 600 > /dev/null
  save_state
  echo "已注入：实例 crashed-instance-A 崩溃后残留 ACTIVE 租约 + Redis 快路径"
  local body
  body=$(printf '{"convId":"%s","interactionId":"%s","message":"%s"}' "$CONV_ID" "after-crash-$(date +%s)" "崩溃后继续发送")
  echo "发送结果：$(post "$body")"
  echo "（预期：code=409「该会话正在其他实例执行」）"
  status
}

expire() {
  load_state
  if [[ -z "$FENCE" ]]; then echo "请先执行 crash"; exit 1; fi
  pg "UPDATE squad_chat.sq_turn_lease SET lease_until=CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE fence_token='$FENCE' AND status='ACTIVE';" > /dev/null
  echo "已把崩溃租约到期时刻改到过去（模拟超过 TTL 未被心跳续租）"
  local body
  body=$(printf '{"convId":"%s","interactionId":"%s","message":"%s"}' "$CONV_ID" "after-expire-$(date +%s)" "过期后再次发送")
  echo "发送结果：$(post "$body")"
  echo "（预期：旧租约迁移为 EXPIRED、Redis 键被清理、新租约 ACTIVE 且发送成功）"
  status
}

cleanup() {
  load_state
  pg "UPDATE squad_chat.sq_turn_lease SET status='EXPIRED', version=version+1, last_update_time=CURRENT_TIMESTAMP WHERE session_id='$SESSION_ID' AND status='ACTIVE';" > /dev/null
  rd DEL "squad:v2:lease:$SESSION_ID" > /dev/null
  echo "已收敛测试会话 $CONV_ID 的活跃租约与快路径键（历史行保留供排查）"
  status
}

case "${1:-}" in
  prepare) prepare ;;
  status) status ;;
  conflict) conflict ;;
  crash) crash ;;
  expire) expire ;;
  cleanup) cleanup ;;
  all) prepare; conflict; crash; expire; cleanup ;;
  *) echo "用法: bash tools/repro_turn_lease.sh {prepare|conflict|crash|expire|status|cleanup|all}"; exit 1 ;;
esac
