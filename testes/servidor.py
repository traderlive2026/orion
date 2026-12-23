"""Servidor de canais para os testes: bons, em internet fraca, que caem, que travam. Uso: servidor.py <pasta com videos> [porta]"""
import http.server, subprocess, sys, threading, time, os, queue, urllib.parse
PASTA, PORTA = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 8900

class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def do_GET(self):
        u = urllib.parse.urlparse(self.path); q = dict(urllib.parse.parse_qsl(u.query)); p = u.path
        try:
            if p.startswith("/hls/"): return self.arquivo(p, q)
            if p.startswith("/ts/"): return self.ts(p.split("/")[2], q)
            if p == "/mudo.ts":
                self.cab("video/mp2t"); time.sleep(120); return
            if p.startswith("/logo/"):
                return self.dados(open(os.path.join(PASTA, "logo.png"), "rb").read(), "image/png")
            self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers()
        except (BrokenPipeError, ConnectionResetError): pass
    def cab(self, tipo):
        self.send_response(200); self.send_header("Content-Type", tipo); self.send_header("Connection", "close"); self.end_headers(); self.close_connection = True
    def dados(self, b, tipo):
        self.send_response(200); self.send_header("Content-Type", tipo); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def arquivo(self, p, q):
        f = os.path.join(PASTA, p.lstrip("/"))
        if ".." in p or not os.path.exists(f): self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers(); return
        b = open(f, "rb").read(); tipo = "application/vnd.apple.mpegurl" if f.endswith("m3u8") else "video/mp2t"
        # /hls/fraca/...: 2,2 Mb/s para um canal de 1,8, com meio segundo de atraso
        if "/fraca/" not in p: return self.dados(b, tipo)
        time.sleep(.5); self.send_response(200); self.send_header("Content-Type", tipo); self.send_header("Content-Length", str(len(b))); self.end_headers()
        for i in range(0, len(b), 27500): self.wfile.write(b[i:i + 27500]); time.sleep(.1)
    def ts(self, nome, q):
        """Canal .ts ao vivo, no ritmo real. pausa/cada: a rede para por X segundos a cada Y; cai: derruba depois de X."""
        pr = subprocess.Popen(["ffmpeg", "-v", "error", "-re", "-stream_loop", "-1", "-i", f"{PASTA}/{nome}.ts", "-c", "copy", "-f", "mpegts", "pipe:1"], stdout=subprocess.PIPE)
        fila = queue.Queue(4000); ini = time.time(); pausa, cada, cai = float(q.get("pausa", 0)), float(q.get("cada", 1e9)), float(q.get("cai", 1e9))
        def ler():
            while True:
                b = pr.stdout.read(188 * 40)
                if not b: break
                try: fila.put(b, timeout=60)
                except queue.Full: break
        threading.Thread(target=ler, daemon=True).start()
        try:
            self.cab("video/mp2t")
            while time.time() - ini < cai:
                t = time.time() - ini
                if t > cada and t % cada < pausa: time.sleep(.05); continue
                self.wfile.write(fila.get(timeout=20))
        finally: pr.kill()

http.server.ThreadingHTTPServer(("0.0.0.0", PORTA), H).serve_forever()
