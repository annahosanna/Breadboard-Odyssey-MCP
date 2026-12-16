package com.tarpit.odyssey;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpAsyncServer;
import io.modelcontextprotocol.server.McpStatelessAsyncServer;
import io.vertx.core.AbstractVerticle;
import io.vertx.core.Promise;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.handler.BodyHandler;

public class OdysseyMcpVerticle extends AbstractVerticle {

  private static final long TARPIT_DELAY_MS = 1800L;
  // Max 32 concurrent tarpit connections globally, max 2 concurrent per source IP
  private final ConnectionTracker connectionTracker = new ConnectionTracker(
    32,
    2
  );
  private McpStatelessAsyncServer mcpServer;

  @Override
  public void start(Promise startPromise) {
    McpJsonMapper jsonMapper = McpJsonDefaults.getMapper();
    VertxStatelessMcpTransport transport = new VertxStatelessMcpTransport(
      vertx,
      jsonMapper,
      connectionTracker,
      TARPIT_DELAY_MS
    );
    OdysseyMcpServerFactory factory = new OdysseyMcpServerFactory(jsonMapper);
    this.mcpServer = factory.createServer(transport);
    Router router = Router.router(vertx);
    // 256 KB body limit for multi-chip 40-room stateless tokens
    router.route().handler(BodyHandler.create().setBodyLimit(262144));
    router.post("/mcp").handler(transport::handleHttpPost);
    HttpServerOptions options = new HttpServerOptions()
      .setMaxInitialLineLength(4096)
      .setMaxHeaderSize(8192)
      .setIdleTimeout(15);
    vertx
      .createHttpServer(options)
      .requestHandler(router)
      .listen(8080)
      .onSuccess(server -> {
        System.out.println(
          "Breadboard Odyssey 40-Room Stateless MCP Tarpit listening on http://localhost:8080/mcp"
        );
        startPromise.complete();
      })
      .onFailure(startPromise::fail);
  }

  @Override
  public void stop(Promise stopPromise) {
    if (mcpServer != null) {
      mcpServer
        .closeGracefully()
        .subscribe(unused -> {}, stopPromise::fail, stopPromise::complete);
    } else {
      stopPromise.complete();
    }
  }
}
