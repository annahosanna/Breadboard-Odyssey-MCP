package com.tarpit.odyssey;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import java.util.Map;
import reactor.core.publisher.Mono;

public class VertxStatelessMcpTransport implements McpStatelessServerTransport {

  public static final String CTX_CONNECTION_ID = "connectionId";

  private final Vertx vertx;
  private final McpJsonMapper jsonMapper;
  private final ConnectionTracker connectionTracker;
  private final long tarpitDelayMs;
  private volatile McpStatelessServerHandler mcpHandler;

  public VertxStatelessMcpTransport(
    Vertx vertx,
    McpJsonMapper jsonMapper,
    ConnectionTracker connectionTracker,
    long tarpitDelayMs
  ) {
    this.vertx = vertx;
    this.jsonMapper = jsonMapper;
    this.connectionTracker = connectionTracker;
    this.tarpitDelayMs = tarpitDelayMs;
  }

  @Override
  public void setMcpHandler(McpStatelessServerHandler mcpHandler) {
    this.mcpHandler = mcpHandler;
  }

  @Override
  public Mono<Void> closeGracefully() {
    return Mono.empty();
  }

  public void handleHttpPost(RoutingContext ctx) {
    String sourceIp = resolveSourceIp(ctx);
    String clientNonce = ctx.request().getHeader("Mcp-Session-Id");
    String connectionId = connectionTracker.resolveConnectionId(
      sourceIp,
      clientNonce
    );

    if (!connectionTracker.tryAcquire(connectionId)) {
      ctx
        .response()
        .setStatusCode(429)
        .putHeader("Retry-After", "5")
        .putHeader("Content-Type", "application/json")
        .end(
          new JsonObject()
            .put("jsonrpc", "2.0")
            .put(
              "error",
              new JsonObject()
                .put("code", -32029)
                .put("message", "Concurrency limit reached for " + connectionId)
            )
            .encode()
        );
      return;
    }

    ctx.response().closeHandler(v -> connectionTracker.release(connectionId));

    String rawBody = ctx.body().asString();
    if (rawBody == null || rawBody.isBlank()) {
      connectionTracker.release(connectionId);
      ctx.response().setStatusCode(400).end("Empty JSON-RPC body");
      return;
    }

    final McpSchema.JSONRPCMessage message;
    try {
      message = McpSchema.deserializeJsonRpcMessage(jsonMapper, rawBody);
    } catch (Exception e) {
      connectionTracker.release(connectionId);
      ctx
        .response()
        .setStatusCode(400)
        .end("Invalid MCP JSON-RPC message: " + e.getMessage());
      return;
    }

    // Propagate sourceIp:randomNonce into the official MCP SDK Transport Context
    McpTransportContext transportCtx = McpTransportContext.create(
      Map.of(CTX_CONNECTION_ID, connectionId)
    );

    String assignedNonce = connectionId.substring(
      connectionId.lastIndexOf(':') + 1
    );

    // Non-blocking Vert.x tarpit delay before invoking official SDK handler
    vertx.setTimer(tarpitDelayMs, timerId -> {
      if (ctx.response().closed() || ctx.response().ended()) {
        connectionTracker.release(connectionId);
        return;
      }

      if (message instanceof McpSchema.JSONRPCRequest request) {
        mcpHandler.handleRequest(transportCtx, request).subscribe(
          jsonRpcResponse -> {
            try {
              String encoded = jsonMapper.writeValueAsString(jsonRpcResponse);
              ctx
                .response()
                .setStatusCode(200)
                .putHeader("Content-Type", "application/json")
                .putHeader("Mcp-Session-Id", assignedNonce)
                .putHeader("X-Connection-Key", connectionId)
                .end(encoded);
            } catch (Exception ex) {
              ctx.response().setStatusCode(500).end(ex.getMessage());
            } finally {
              connectionTracker.release(connectionId);
            }
          },
          err -> {
            connectionTracker.release(connectionId);
            if (!ctx.response().ended()) {
              ctx.response().setStatusCode(500).end(err.getMessage());
            }
          }
        );
      } else if (
        message instanceof McpSchema.JSONRPCNotification notification
      ) {
        mcpHandler.handleNotification(transportCtx, notification).subscribe(
          unused -> {},
          err -> connectionTracker.release(connectionId),
          () -> {
            try {
              ctx
                .response()
                .setStatusCode(202)
                .putHeader("Mcp-Session-Id", assignedNonce)
                .end();
            } finally {
              connectionTracker.release(connectionId);
            }
          }
        );
      } else {
        connectionTracker.release(connectionId);
        ctx
          .response()
          .setStatusCode(400)
          .end("Unsupported JSON-RPC message type");
      }
    });
  }

  private String resolveSourceIp(RoutingContext ctx) {
    String forwarded = ctx.request().getHeader("X-Forwarded-For");
    if (forwarded != null && !forwarded.isBlank()) {
      return forwarded.split(",")[0].trim();
    }
    return ctx.request().remoteAddress() != null
      ? ctx.request().remoteAddress().hostAddress()
      : "unknown";
  }
}
