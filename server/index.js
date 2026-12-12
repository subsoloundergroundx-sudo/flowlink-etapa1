const http = require("http");
const { WebSocketServer } = require("ws");

const PORT = process.env.PORT || 10000;
const rooms = new Map(); // code -> { tv, phone }

function newCode() {
  let code;
  do {
    code = String(Math.floor(1000 + Math.random() * 9000));
  } while (rooms.has(code));
  return code;
}

function send(ws, obj) {
  if (ws && ws.readyState === 1) ws.send(JSON.stringify(obj));
}

// Health check para o Render e para acordar o serviço.
const server = http.createServer((req, res) => {
  res.writeHead(200, { "Content-Type": "text/plain" });
  res.end("FlowLink server ok");
});

const wss = new WebSocketServer({ server });

wss.on("connection", (ws) => {
  ws.isAlive = true;
  ws.on("pong", () => (ws.isAlive = true));
  ws.room = null;
  ws.role = null;

  ws.on("message", (raw) => {
    let msg;
    try {
      msg = JSON.parse(raw);
    } catch {
      return send(ws, { type: "error", error: "json_invalido" });
    }

    // TV cria uma sala e recebe um código de 4 dígitos.
    if (msg.type === "create") {
      const code = newCode();
      rooms.set(code, { tv: ws, phone: null });
      ws.room = code;
      ws.role = "tv";
      return send(ws, { type: "created", code });
    }

    // Celular entra na sala pelo código.
    if (msg.type === "join") {
      const room = rooms.get(String(msg.code));
      if (!room || !room.tv) return send(ws, { type: "error", error: "codigo_invalido" });
      if (room.phone) return send(ws, { type: "error", error: "sala_ocupada" });
      room.phone = ws;
      ws.room = String(msg.code);
      ws.role = "phone";
      send(ws, { type: "joined", code: ws.room });
      return send(room.tv, { type: "paired" });
    }

    // Qualquer outra mensagem (comandos, links, estado) vai para o outro lado da sala.
    if (ws.room && rooms.has(ws.room)) {
      const room = rooms.get(ws.room);
      const peer = ws.role === "tv" ? room.phone : room.tv;
      return send(peer, { type: "relay", payload: msg });
    }

    send(ws, { type: "error", error: "sem_sala" });
  });

  ws.on("close", () => {
    if (!ws.room || !rooms.has(ws.room)) return;
    const room = rooms.get(ws.room);
    const peer = ws.role === "tv" ? room.phone : room.tv;
    send(peer, { type: "peer_disconnected" });
    // Se a TV sair, a sala inteira é encerrada.
    if (ws.role === "tv") rooms.delete(ws.room);
    else room.phone = null;
  });
});

// Ping a cada 30s para derrubar conexões mortas.
const heartbeat = setInterval(() => {
  wss.clients.forEach((ws) => {
    if (!ws.isAlive) return ws.terminate();
    ws.isAlive = false;
    ws.ping();
  });
}, 30000);

wss.on("close", () => clearInterval(heartbeat));

server.listen(PORT, () => {
  console.log(`FlowLink server na porta ${PORT}`);
});
