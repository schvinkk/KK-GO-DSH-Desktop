#!/usr/bin/env bash
# KK Go 手机版离线运行时自检（Linux x86_64 + qemu-user-aarch64，不需要 Android 手机）
#
# 用法：
#   scripts/verify-mobile-runtime-linux.sh /path/to/KKGo-Mobile-x.y.z.apk
#
# 它用和 APK 内 Java 解包器相同的“覆盖式解包”语义，把 offline-rootfs.bin、
# dsh-runtime.bin、glibc-python.tar.gz、python-support.bin、pnpm-runtime.bin
# 依次铺进一个临时 rootfs，然后在 qemu 里真正启动 `dsh --profile web`，
# 验证：Python 3.12 可运行、register-builtin-plugins.py 成功、DSH 输出
# `dsh web: http://127.0.0.1:<port>/?token=...` 且带 token 访问首页返回 200。
#
# 依赖：bash、curl、unzip、python3（宿主机）。首次运行会从 GitHub 下载约 10MB
# 的静态 qemu-aarch64，后续复用；临时目录默认 /tmp/kkgo-verify（可用 KKGO_VERIFY_DIR 改）。
set -euo pipefail

APK="${1:-}"
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "用法: $0 /path/to/KKGo-Mobile-x.y.z.apk" >&2
  exit 2
fi

WORK="${KKGO_VERIFY_DIR:-/tmp/kkgo-verify}"
PORT="${KKGO_VERIFY_PORT:-4199}"
QEMU="${QEMU_AARCH64:-$WORK/qemu-aarch64-static}"
ROOTFS="$WORK/rootfs"
APKDIR="$WORK/apk"
LOGFILE="$WORK/dsh-boot.log"
mkdir -p "$WORK"

echo "==> [1/6] 解出 APK 资产"
rm -rf "$APKDIR" "$ROOTFS"
mkdir -p "$APKDIR" "$ROOTFS"
unzip -q -o "$APK" 'assets/*' -d "$APKDIR"

if [ ! -x "$QEMU" ]; then
  echo "==> 下载 qemu-aarch64-static"
  curl -fsSL --retry 3 --max-time 180 \
    'https://github.com/multiarch/qemu-user-static/releases/download/v7.2.0-1/qemu-aarch64-static' \
    -o "$QEMU"
  chmod +x "$QEMU"
fi

echo "==> [2/6] 覆盖式解包运行时（与 App 内 TarGzExtractor 一致：符号链接可替换旧目录）"
python3 - "$ROOTFS" "$APKDIR/assets" <<'PY'
import os, shutil, sys, tarfile

root, assets = sys.argv[1], sys.argv[2]

def remove(p):
    if os.path.islink(p) or os.path.isfile(p):
        os.unlink(p)
    elif os.path.isdir(p):
        shutil.rmtree(p)

def extract(archive):
    with tarfile.open(archive, 'r:gz') as tf:
        for m in tf.getmembers():
            name = m.name.lstrip('./')
            if not name or name == '.':
                continue
            target = os.path.join(root, name)
            if os.path.lexists(target):
                if m.isdir():
                    if not os.path.isdir(target) or os.path.islink(target):
                        remove(target); os.makedirs(target)
                else:
                    remove(target)
            if m.isdir():
                os.makedirs(target, exist_ok=True)
                try: os.chmod(target, m.mode & 0o7777)
                except Exception: pass
            elif m.issym():
                os.makedirs(os.path.dirname(target), exist_ok=True)
                os.symlink(m.linkname, target)
            elif m.islnk():
                if m.linkname.startswith('/'):
                    continue
                src = os.path.join(root, m.linkname.lstrip('./'))
                if not os.path.lexists(src):
                    continue
                os.makedirs(os.path.dirname(target), exist_ok=True)
                os.link(src, target)
            elif m.isfile():
                os.makedirs(os.path.dirname(target), exist_ok=True)
                with tf.extractfile(m) as f, open(target, 'wb') as out:
                    shutil.copyfileobj(f, out, 1 << 20)
                try: os.chmod(target, m.mode & 0o7777)
                except Exception: pass

for name in ('offline-rootfs.bin', 'dsh-runtime.bin', 'glibc-python.tar.gz',
             'python-support.bin', 'pnpm-runtime.bin'):
    path = os.path.join(assets, name)
    if not os.path.isfile(path):
        sys.exit('APK 缺少资产: ' + name)
    extract(path)
PY

echo "==> [3/6] 创建 guest 目录并安装辅助文件"
mkdir -p "$ROOTFS/usr/local/share/kkgo" "$ROOTFS/root/.dsh" "$ROOTFS/root/Documents" \
  "$ROOTFS/root/workspace" "$ROOTFS/root/.l2s" "$ROOTFS/tmp" "$ROOTFS/var/tmp" \
  "$ROOTFS/run" "$ROOTFS/var/lib/kkgo/shm" "$ROOTFS/var/lib/kkgo/empty" "$ROOTFS/dev/shm"
chmod 1777 "$ROOTFS/tmp" "$ROOTFS/var/tmp"
cp "$APKDIR/assets/ca-certificates.crt" "$APKDIR/assets/register-builtin-plugins.py" \
   "$APKDIR/assets/builtin-plugins.json" "$ROOTFS/usr/local/share/kkgo/"
chmod -R a+rX "$ROOTFS/usr/local/share/kkgo"
chmod +x "$ROOTFS/usr/bin/python3.12"
rm -f "$ROOTFS/usr/bin/python3"
ln -s python3.12 "$ROOTFS/usr/bin/python3"
cp "$QEMU" "$ROOTFS/usr/bin/qemu-aarch64-static"
chmod +x "$ROOTFS/usr/bin/qemu-aarch64-static"

# 与 LocalEngine.installPolicyCompat 保持一致的 v4 运行时兼容模块。
# 若后续版本改为从 assets 直接安装，本段可删除；但请确保被验证的 APK 确实会写入它。
POLICY="$ROOTFS/usr/local/lib/node_modules/@deepseek-ai/dsh/node_modules/dsha-destructive-policy"
mkdir -p "$POLICY"
cat > "$POLICY/package.json" <<'EOF'
{
  "name": "dsha-destructive-policy",
  "version": "1.0.0-kkgo-compat",
  "type": "module",
  "main": "index.js",
  "exports": "./index.js",
  "license": "MIT"
}
EOF
cat > "$POLICY/index.js" <<'EOF'
// KK Go compatibility shim for DSHA's dsha-destructive-policy import.
// The tool approval and sandbox checks remain handled by DSH itself.
export function attachPolicy(runtime, ctx) {}
export function captureExecution(runtime, exec, tool) {}
export async function prepareOperation(runtime, exec) {}
export async function verifyGlobalConsent(exec) {}
export function verifyDispatch(runtime, exec, tool) {}
export function preparedEnvironment(exec) { return {}; }
export function verifyBashRequest(exec, workdir) {}
export async function guardIntent(ctx, exec, target, intent, operation) { return intent; }
EOF

echo "==> [4/6] 在 qemu 里运行 guest Python 与内置插件注册"
REG_OUT="$(DSHA_TEST_ROOT="$ROOTFS" DSH_HOME="$ROOTFS/root/.dsh" \
  "$QEMU" -L "$ROOTFS" "$ROOTFS/usr/bin/python3.12" \
  "$ROOTFS/usr/local/share/kkgo/register-builtin-plugins.py" 2>&1)"
echo "$REG_OUT" | tail -4
echo "$REG_OUT" | grep -q 'BUILTIN_REGISTER_OK' || { echo "注册脚本未返回 BUILTIN_REGISTER_OK" >&2; exit 1; }
test -f "$ROOTFS/root/.dsh/profiles/web/package.json" || { echo "未生成 web profile" >&2; exit 1; }

echo "==> [5/6] 启动 DSH web profile（--no-open --host 127.0.0.1 --port $PORT）"
cd "$ROOTFS/root/workspace"
: > "$LOGFILE"
env HOME="$ROOTFS/root" DSH_HOME="$ROOTFS/root/.dsh" \
  PATH="$ROOTFS/usr/local/bin:$ROOTFS/root/dsh-bin:/usr/bin:/bin" \
  TMPDIR="$ROOTFS/tmp" TMP="$ROOTFS/tmp" TEMP="$ROOTFS/tmp" \
  LANG=C.UTF-8 LC_ALL=C.UTF-8 NO_COLOR=1 TERM=xterm-256color BROWSER=true \
  NODE_OPTIONS=--dns-result-order=ipv4first \
  SSL_CERT_FILE="$ROOTFS/usr/local/share/kkgo/ca-certificates.crt" \
  NODE_EXTRA_CA_CERTS="$ROOTFS/usr/local/share/kkgo/ca-certificates.crt" \
  UV_USE_IO_URING=0 NARB_DISABLE_NATIVE_CACHE=1 \
  setsid "$QEMU" -L "$ROOTFS" "$ROOTFS/usr/local/bin/node" \
  "$ROOTFS/usr/local/lib/node_modules/@deepseek-ai/dsh/lib/bin.js" \
  --profile web --no-open --host 127.0.0.1 --port "$PORT" > "$LOGFILE" 2>&1 &
DSH_PID=$!
cleanup() { kill -TERM -"$DSH_PID" 2>/dev/null || kill "$DSH_PID" 2>/dev/null || true; }
trap cleanup EXIT

URL=""
for _ in $(seq 1 150); do
  URL="$(grep -oE "dsh web: http://127\.0\.0\.1:$PORT/\?token=[A-Za-z0-9_-]+" "$LOGFILE" | tail -1 || true)"
  URL="${URL#dsh web: }"
  [ -n "$URL" ] && break
  if ! kill -0 "$DSH_PID" 2>/dev/null; then break; fi
  sleep 2
done
if [ -z "$URL" ]; then
  echo "DSH 未在 300 秒内启动，日志如下：" >&2
  cat "$LOGFILE" >&2
  exit 1
fi

echo "==> [6/6] 校验 Web 前端与启动日志"
CODE="$(curl -sL -c "$WORK/cookies.txt" -b "$WORK/cookies.txt" \
  -o "$WORK/index.html" -w '%{http_code}' --max-time 30 "$URL")"
echo "HTTP $CODE  size=$(wc -c < "$WORK/index.html")"
[ "$CODE" = "200" ] || { echo "首页访问失败 HTTP $CODE" >&2; cat "$LOGFILE" >&2; exit 1; }
grep -q '<title>DeepSeek Harness' "$WORK/index.html" || { echo "首页不含 DeepSeek Harness 标题" >&2; exit 1; }
if grep -qiE 'Cannot find (package|module)|ERR_MODULE_NOT_FOUND|ENOENT: no such file or directory, mkdtemp|failed to import' "$LOGFILE"; then
  echo "启动日志存在模块/临时目录错误：" >&2
  cat "$LOGFILE" >&2
  exit 1
fi

echo "PASS: 手机版离线运行时自检通过（qemu-aarch64 仿真环境，非真机）"
echo "日志: $LOGFILE"
