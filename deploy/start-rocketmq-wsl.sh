#!/usr/bin/env bash
set -euo pipefail
distribution="${1:?Pass the extracted RocketMQ 5.5.1 directory}"
state="${HMDP_ROCKETMQ_STATE:-/var/lib/hmdp-rocketmq}"
mkdir -p "$state"
# Windows talks directly to the WSL adapter when localhost forwarding is unavailable.
broker_ip="${HMDP_ROCKETMQ_BROKER_IP:-$(hostname -I | awk '{print $1}')}"
cat > "$state/broker.conf" <<EOF
brokerClusterName=HmdpLocal
brokerName=hmdp-local
brokerId=0
brokerIP1=$broker_ip
listenPort=10911
storePathRootDir=$state/store
storePathCommitLog=$state/store/commitlog
flushDiskType=SYNC_FLUSH
autoCreateTopicEnable=false
EOF
# The packaged scripts have multi-gigabyte defaults. This single-node dev deployment needs less.
export JAVA_OPT_EXT="-Xms128m -Xmx512m -Duser.home=$state"
export NAMESRV_ADDR="127.0.0.1:9876"
export ROCKETMQ_HOME="$distribution"
start() {
    local name="$1"
    shift
    if [[ -s "$state/$name.pid" ]] && kill -0 "$(cat "$state/$name.pid")" 2>/dev/null; then
        return
    fi
    nohup bash "$distribution/bin/$name" "$@" > "$state/$name.log" 2>&1 < /dev/null &
    echo "$!" > "$state/$name.pid"
}
start mqnamesrv
for i in {1..20}; do
    if (echo > /dev/tcp/127.0.0.1/9876) 2>/dev/null; then break; fi
    sleep 1
done
start mqbroker -n "$NAMESRV_ADDR" -c "$state/broker.conf"
for i in {1..20}; do
    bash "$distribution/bin/mqadmin" updateTopic -n "$NAMESRV_ADDR" -b 127.0.0.1:10911 -t hmdp-voucher-orders -r 4 -w 4 > "$state/topic.log" 2>&1 || true
    if grep -q "create topic .* success" "$state/topic.log"; then
        exit 0
    fi
    sleep 2
done
cat "$state/topic.log" >&2
exit 1
