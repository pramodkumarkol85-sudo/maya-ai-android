export default {
  async fetch(request) {
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/") {
      return Response.json({
        app: "Maya AI",
        status: "running",
        message: "Maya backend is ready"
      });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return Response.json({
        status: "ok"
      });
    }

    return Response.json(
      { error: "Not Found" },
      { status: 404 }
    );
  }
};
