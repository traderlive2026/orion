"""Lê a tela do Android (uiautomator) e devolve o centro do botão com um dos textos pedidos."""
import re, sys
t = sys.stdin.read()
for n in re.findall(r"<node [^>]*>", t):
    x = re.search(r' text="([^"]*)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if x and b and x.group(1).strip().lower() in [a.lower() for a in sys.argv[1:]]:
        a = list(map(int, b.groups())); print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2); break
