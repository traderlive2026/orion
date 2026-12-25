# Testa as 4 câmeras. O link é colado na hora e a senha não é gravada em lugar nenhum.
import re, time, http.cookiejar, urllib.request as R, urllib.error
from urllib.parse import urljoin, unquote
while True:
    link = input("Cole o link de UMA câmera (inteiro, com usuário e senha) e aperte Enter:\n").strip()
    m = re.match(r"(https?://)?([^:/@\s]+):([^@/\s]+)@([^/\s]+)", link)
    if m: break
    print("\nEsse link não tem usuário e senha. Ele é assim: https://usuario:senha@servidor/cam1/index.m3u8\n")
usuario, senha = unquote(m[2]), unquote(m[3])
BASE = (m[1] or "https://") + m[4]
g = R.HTTPPasswordMgrWithPriorAuth(); g.add_password(None, BASE, usuario, senha, is_authenticated=True)
rede = R.build_opener(R.HTTPCookieProcessor(http.cookiejar.CookieJar()), R.HTTPBasicAuthHandler(g))
def baixar(u):
    with rede.open(u, timeout=20) as r: return r.geturl(), r.read()
saida = open("resultado.txt", "w", encoding="utf-8")
def diz(*x):
    print(*x, flush=True); print(*x, file=saida, flush=True)
def testar(n):
    u, b = baixar(f"{BASE}/cam{n}/index.m3u8"); t = b.decode("utf-8", "replace")
    if not t.startswith("#EXTM3U"): return diz("  PROBLEMA: a resposta não é um vídeo.")
    for l in t.splitlines():
        if l.startswith("#EXT-X-STREAM-INF"): diz("  formato:", l.split(":", 1)[1])
    if "#EXT-X-STREAM-INF" in t:
        ls = t.splitlines(); i = next(i for i, l in enumerate(ls) if l.startswith("#EXT-X-STREAM-INF"))
        u, b = baixar(urljoin(u, next(l for l in ls[i + 1:] if l and not l.startswith("#")))); t = b.decode("utf-8", "replace")
    def pedacos(t):
        r, d = [], 0
        for l in t.splitlines():
            if l.startswith("#EXTINF:"): d = float(l[8:].split(",")[0])
            elif l and not l.startswith("#"): r.append((l, d))
        return r
    p = pedacos(t)
    if not p: return diz("  PROBLEMA: a câmera não está mandando vídeo (nenhum pedaço).")
    m = re.search(r'#EXT-X-MAP:URI="([^"]+)"', t)
    diz("  tipo:", "fMP4" if m else "TS", "| duração dos pedaços:", [round(d, 1) for _, d in p[-4:]])
    if m: diz("  início do vídeo:", len(baixar(urljoin(u, m[1]))[1]), "bytes")
    a = time.time(); bs = sum(len(baixar(urljoin(u, l))[1]) for l, _ in p[-2:]); g = time.time() - a; d = sum(d for _, d in p[-2:])
    diz(f"  baixou {bs/1024:.0f} KB ({d:.1f} s de vídeo) em {g:.1f} s", "-> LENTO, trava" if g > d else "-> velocidade boa")
    if not bs: return diz("  PROBLEMA: os pedaços vieram vazios.")
    time.sleep(min(10, max(3, p[-1][1] * 2)))
    novo = pedacos(baixar(u)[1].decode("utf-8", "replace"))
    diz("  OK: vídeo ao vivo chegando." if novo and novo[-1][0] != p[-1][0] else "  PROBLEMA: o vídeo está parado, não chega pedaço novo.")
for n in (1, 2, 3, 4):
    diz(f"\nCâmera {n}"); a = time.time()
    try: testar(n)
    except urllib.error.HTTPError as e:
        if e.code == 401: diz("  PROBLEMA: usuário ou senha recusados. Parei aqui."); break
        diz(f"  PROBLEMA: o servidor respondeu {e.code}", "(câmera fora do ar)" if e.code in (404, 500) else "")
    except Exception as e: diz("  PROBLEMA:", type(e).__name__, str(e)[:150])
    diz(f"  tempo total: {time.time()-a:.1f} s")
