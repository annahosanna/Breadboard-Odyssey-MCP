#!/usr/bin/env bash
set -euo pipefail

APP_NAME="breadboard-odyssey-mcp"
BUILD_TOOL="${1:-maven}" # "maven" | "gradle" | "trace"

if ! command -v native-image >/dev/null 2>&1; then
    echo "ERROR: GraalVM 'native-image' not found on PATH."
    echo "Install GraalVM for JDK 21 (e.g. 'sdk install java 21.0.5-graal') and export JAVA_HOME."
    exit 1
fi

echo "==> Using GraalVM: $(native-image --version)"

if [[ "$BUILD_TOOL" == "trace" ]]; then
    echo "==> Building fat JAR and running GraalVM tracing agent to capture reflection metadata..."
    mvn -q clean package
    META_DIR="src/main/resources/META-INF/native-image/com.tarpit/${APP_NAME}"
    mkdir -p "$META_DIR"

    java -agentlib:native-image-agent=config-merge-dir="$META_DIR" \
         -jar "target/${APP_NAME}-3.0.0.jar" &
    SERVER_PID=$!
    sleep 2

    # Exercise initialize, tools/list, and tools/call so Jackson/MCP records are traced
    curl -s -X POST http://localhost:8080/mcp \
      -H "Content-Type: application/json" \
      -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"trace","version":"1.0"}}}' >/dev/null

    curl -s -X POST http://localhost:8080/mcp \
      -H "Content-Type: application/json" \
      -d '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' >/dev/null

    curl -s -X POST http://localhost:8080/mcp \
      -H "Content-Type: application/json" \
      -d '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"run_simulation_ticks","arguments":{"ticks":2}}}' >/dev/null

    kill "$SERVER_PID" 2>/dev/null || true
    wait "$SERVER_PID" 2>/dev/null || true
    echo "==> Updated native-image metadata in $META_DIR"
    BUILD_TOOL="maven"
fi

if [[ "$BUILD_TOOL" == "gradle" ]]; then
    echo "==> Compiling GraalVM native binary via Gradle..."
    ./gradlew clean nativeCompile
    BINARY_PATH="build/native/nativeCompile/${APP_NAME}"
else
    echo "==> Compiling GraalVM native binary via Maven..."
    mvn -Pnative -DskipTests clean package
    BINARY_PATH="target/${APP_NAME}"
fi

chmod +x "$BINARY_PATH"
echo "==> Native binary ready: $BINARY_PATH ($(du -h "$BINARY_PATH" | cut -f1))"
echo "==> Run with: TARPIT_SECRET=\$(openssl rand -hex 32) $BINARY_PATH -Xmx64m"
