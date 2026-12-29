#!/bin/bash
set -e

# 日志函数
log() {
  echo "[$(date +'%Y-%m-%d %H:%M:%S')] $1"
}

# 需要确保存在的目录
DIRS=(
  "/opt/cordys/data/mysql"
  "/opt/cordys/conf/mysql"
  "/opt/cordys/logs/cordys-crm"
  "/opt/cordys/logs/mcp-server"
  "/opt/cordys/logs/cockpit"
  "/opt/cordys/data/files"
  "/opt/cordys/data/redis"
  "/opt/cordys/conf/redis"
)

log "开始检查并创建必要目录..."
for d in "${DIRS[@]}"; do
  if [ ! -d "$d" ]; then
    log "创建目录: $d"
    mkdir -p "$d"
  else
    log "目录已存在: $d"
  fi
done

# 通用配置文件复制函数
copy_conf() {
  local source="$1"
  local target="$2"
  local name="$3"

  if [ ! -f "$target" ]; then
    log "$name 配置文件不存在，复制默认配置: $source -> $target"
    cp "$source" "$target"
  else
    log "$name 配置文件已存在: $target"
  fi
}

# 应用配置文件
copy_conf "/installer/conf/cordys-crm.properties" "/opt/cordys/conf/cordys-crm.properties" "Cordys CRM"
copy_conf "/installer/conf/mysql/my.cnf"           "/opt/cordys/conf/mysql/my.cnf"        "MySQL"

# 仅恢复数据卷时，直接启用 AOF 会使 Redis 跳过原有的 RDB 快照。
redis_data=/opt/cordys/data/redis
redis_conf=/opt/cordys/conf/redis/redis.conf
redis_template=/installer/conf/redis/redis.conf
if [ ! -f "$redis_conf" ] && [ -f "$redis_data/dump.rdb" ] &&
   [ ! -s "$redis_data/appendonly.aof" ] && [ ! -s "$redis_data/appendonlydir/appendonly.aof.manifest" ]; then
  log "检测到仅有 Redis 快照，保留 RDB 加载方式。请在线开启 AOF，确认首次重写成功后保存配置。"
  # 多个服务共用初始化脚本，临时文件放在递归设置权限的目录之外。
  (
    redis_tmp=$(mktemp /tmp/cordys-redis.XXXXXX)
    trap 'rm -f -- "$redis_tmp"' EXIT
    sed 's/^appendonly yes$/appendonly no/' "$redis_template" > "$redis_tmp"
    grep -qx 'appendonly no' "$redis_tmp"
    mv -n "$redis_tmp" "$redis_conf"
  )
else
  copy_conf "$redis_template" "$redis_conf" "Redis"
fi

# 仅在目录存在时再设置权限
if [ -d "/opt/cordys" ]; then
  log "设置目录权限: /opt/cordys"
  chmod -R 777 /opt/cordys
fi

log "目录初始化完成。"
