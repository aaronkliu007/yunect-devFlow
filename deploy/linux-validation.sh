#!/bin/sh
# Start the standalone validation bundle on a Linux Docker host.
set -eu
cd "$(dirname "$0")/.."
compose() {
    docker compose -p devflow-validation -f deploy/compose.validation.yml "$@"
}
address() {
    compose port web 8080
}
case "${1:-start}" in
    start)
        python3 verify-validation-bundle.py
        compose up -d --build
        endpoint=$(address)
        attempts=0
        until curl -fsS --max-time 4 "http://$endpoint/healthz" >/dev/null 2>&1 &&
              compose exec -T web wget -T 4 -qO /dev/null http://devflow-api:8080/actuator/health; do
            attempts=$((attempts + 1))
            if [ "$attempts" -ge 90 ]; then
                echo "后端尚未就绪，请执行 sh deploy/linux-validation.sh logs 查看启动日志。" >&2
                exit 1
            fi
            sleep 2
        done
        printf 'DevFlow 已就绪 http://%s\n' "$endpoint"
        printf '首次使用请执行 sh deploy/linux-validation.sh init\n'
        ;;
    init)
        compose exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-account
        compose exec devflow-api java -jar /app/devflow.jar --devflow-bootstrap-tenant
        ;;
    address) address ;;
    logs) compose logs --tail=120 devflow-api db web ;;
    *) echo '用法: sh deploy/linux-validation.sh [start|init|address|logs]' >&2; exit 2 ;;
esac
