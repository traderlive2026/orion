"""Servidor de canais para os testes: bons, em internet fraca, que caem, que travam. Uso: servidor.py <pasta com videos> [porta]"""
import hashlib, http.server, json, subprocess, sys, threading, time, os, queue, urllib.parse
PASTA, PORTA = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 8900
APK = "app/build/outputs/apk/debug/app-debug.apk"

def xtream(q):
    if "password=certa" not in q: return '{"user_info":{"auth":0}}'
    for k, v in (("get_live_categories", '[{"category_id":"1","category_name":"Abertos"},{"category_id":"9","category_name":"Adultos"}]'),
        ("get_live_streams", '[{"num":1,"name":"Um HD","stream_id":10,"category_id":"1","is_adult":"0"},{"name":"Noite","stream_id":11,"category_id":"9"},{"name":"Dois","stream_id":12,"category_id":1,"is_adult":1}]'),
        ("get_vod_categories", '[{"category_id":"3","category_name":"Drama"}]'), ("get_vod_streams", '[{"name":"Filme A","stream_id":77,"category_id":"3","container_extension":"mkv","rating":null}]'),
        ("get_series_categories", "[]"), ("get_series_info", '{"episodes":{"1":[{"id":"501","episode_num":1,"title":"Piloto","season":1}],"2":[{"id":"502","episode_num":1,"title":"Volta","container_extension":"mkv","season":2}]}}'),
        ("get_series", '[{"name":"Serie S","series_id":5,"category_id":"4"}]')):
        if k in q: return v
    return '{"user_info":{"auth":1,"status":"Active"}}'

def portal(q, auth):
    if "handshake" in q: return '{"js":{"token":"ABC"}}'
    if auth != "Bearer ABC": return "Authorization failed."
    for k, v in (("get_genres", '{"js":[{"id":"1","title":"Notícias"}]}'), ("get_all_channels", '{"js":{"data":[{"id":"1","name":"Canal P","cmd":"ffmpeg http://localhost/ch/1_","tv_genre_id":"1","censored":0},{"id":"2","name":"Canal Q","cmd":"x","tv_genre_id":"1","censored":1}]}}'),
        ("create_link", '{"js":{"cmd":"ffmpeg http://srv/live/1.ts?play_token=z"}}')):
        if k in q: return v
    return '{"js":[]}'

class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def do_GET(self):
        u = urllib.parse.urlparse(self.path); q = dict(urllib.parse.parse_qsl(u.query)); p = u.path
        try:
            if p.startswith("/hls/"): return self.arquivo(p, q)
            if p.startswith("/ts/"): return self.ts(p.split("/")[2], q)
            if p == "/semext/canal": self.send_response(302); self.send_header("Location", "/hls/h264/index.m3u8?t=1"); self.send_header("Content-Length", "0"); return self.end_headers()
            if p == "/vai/canal.ts": self.send_response(301); self.send_header("Location", "/ts/h264/z.ts"); self.send_header("Content-Length", "0"); return self.end_headers()
            if p == "/versao.json":
                b = open(APK, "rb").read(); u0 = "http://" + self.headers["Host"]
                return self.dados(json.dumps({"codigo": 99999, "nome": "9.9.9", "apk": u0 + "/novo.apk", "sha256": hashlib.sha256(b).hexdigest(), "novidades": "Teste da atualização"}).encode(), "application/json")
            if p == "/novo.apk": return self.apk()
            if p == "/mudo.ts":
                self.cab("video/mp2t"); time.sleep(120); return
            if p == "/canais.m3u":
                b = "http://" + self.headers["Host"]; c = [("HLS H264", "/hls/h264/index.m3u8"), ("HLS H265", "/hls/h265/index.m3u8"), ("TS H264", "/ts/h264/a.ts"), ("TS H265", "/ts/h265/a.ts"), ("Rede fraca HLS", "/hls/fraca/index.m3u8"), ("Rede falha TS", "/ts/h264/b.ts?pausa=4&cada=18"), ("Nao existe", "/nada.m3u8"), ("Oscila HLS", "/hls/oscila/index.m3u8")] + [(f"Extra {i}", f"/hls/h264/index.m3u8?{i}") for i in range(60)]
                return self.dados(("#EXTM3U\n" + "".join(f'#EXTINF:-1 group-title="A" tvg-logo="{b}/logo/{i}.png",{n}\n{b}{u}\n' for i, (n, u) in enumerate(c))).encode(), "audio/x-mpegurl")
            if p == "/player_api.php": return self.dados(xtream(u.query).encode(), "application/json")
            if p == "/portal.php": return self.dados(portal(u.query, self.headers.get("Authorization")).encode(), "application/json")
            if p.startswith("/logo/"):
                return self.dados(open(os.path.join(PASTA, "logo.png"), "rb").read(), "image/png")
            self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers()
        except (BrokenPipeError, ConnectionResetError): pass
    vezes = [0]
    def apk(self):
        """Internet ruim: a primeira conexão cai na metade; depois precisa continuar de onde parou."""
        b = open(APK, "rb").read(); r = self.headers.get("Range"); de = int(r[6:].split("-")[0]) if r else 0; H.vezes[0] += 1; cai = H.vezes[0] % 2 == 1 and de == 0
        self.send_response(206 if de else 200); self.send_header("Content-Length", str(len(b) - de)); self.send_header("Connection", "close"); self.end_headers(); self.close_connection = True
        fim = len(b) // 2 if cai else len(b)
        for i in range(de, fim, 262144): self.wfile.write(b[i:min(fim, i + 262144)]); time.sleep(.1)
    def cab(self, tipo):
        self.send_response(200); self.send_header("Content-Type", tipo); self.send_header("Connection", "close"); self.end_headers(); self.close_connection = True
    def dados(self, b, tipo):
        self.send_response(200); self.send_header("Content-Type", tipo); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def arquivo(self, p, q):
        f = os.path.join(PASTA, p.lstrip("/"))
        if ".." in p or not os.path.exists(f): self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers(); return
        b = open(f, "rb").read(); tipo = "application/vnd.apple.mpegurl" if f.endswith("m3u8") else "video/mp2t"
        # fraca: 3,2 Mb/s com meio segundo de atraso; pessima: 1,6 Mb/s, menos que o canal; oscila: 8 Mb/s e, a cada 20 s, 5 s quase parada
        v = next((k for k in ("fraca", "pessima", "oscila") if f"/{k}/" in p), None)
        if not v: return self.dados(b, tipo)
        pedaco = {"fraca": 40000, "pessima": 20000, "oscila": 100000}[v]
        time.sleep(.5); self.send_response(200); self.send_header("Content-Type", tipo); self.send_header("Content-Length", str(len(b))); self.end_headers()
        for i in range(0, len(b), pedaco):
            self.wfile.write(b[i:i + pedaco]); time.sleep(.1)
            while v == "oscila" and time.time() % 25 > 20: time.sleep(.1)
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
