#!/usr/bin/env python3
"""Treina do zero a rede que entende a conversa da AQUILA: assunto e tom de uma frase. Só usa numpy.

Uso: python treino/treinar.py            treina com frases.txt, mede com prova.txt e grava app/src/main/assets/mente.bin
Nenhum modelo pronto entra aqui: os pesos começam em números aleatórios e aprendem só com frases.txt.
A conta das pistas (pedaços de palavra) precisa ser igual à de Mind.kt; MindTest confere as duas.
"""
import itertools, multiprocessing, pathlib, random, re, struct, sys, time, unicodedata
import numpy as np

AQUI = pathlib.Path(__file__).parent
SAIDA = AQUI.parent / "app/src/main/assets/mente.bin"
CAIXAS, LARGURA, MEIO = 16384, 24, 48
TONS = ["bom", "ruim", "neutro"]
POR_RECEITA, JUNTAR, VOLTAS, LOTE, SEMENTE, REDES = 90, 4, 12, 64, 7, 5

def dobra(t):
    return "".join(unicodedata.normalize("NFD", c)[0].lower() for c in t)

def caixa(t):
    h = 2166136261
    for c in t.encode("utf-8"): h = ((h ^ c) * 16777619) & 0xFFFFFFFF
    return (h ^ (h >> 15)) % CAIXAS

def pistas(frase):
    p = re.findall(r"[a-z0-9]+", dobra(frase))
    r = {"p" + x for x in p} | {"d" + a + " " + b for a, b in zip(p, p[1:])}
    for x in p:
        if len(x) > 3:
            y = "<" + x + ">"
            r |= {"l" + y[i:i + n] for n in (4, 5) for i in range(len(y) - n + 1)}
    return sorted({caixa(x) for x in r})

def abre(receita, quantas, sorte):
    partes = [x[1:-1].split("|") if x.startswith("{") else [x] for x in re.findall(r"\{[^}]*\}|[^{]+", receita)]
    total = int(np.prod([len(x) for x in partes]))
    todas = itertools.product(*partes) if 1 < total <= quantas or total == 1 else ([sorte.choice(x) for x in partes] for _ in range(quantas))
    return {re.sub(r"\s+", " ", "".join(x)).strip() for x in todas}

def receitas():
    rotulo = None
    for linha in (AQUI / "frases.txt").read_text(encoding="utf-8").splitlines():
        if not linha.strip() or linha.startswith("#"): continue
        if linha.startswith("["): rotulo = tuple(linha.strip("[] ").split("/"))
        else: yield rotulo, linha

def dicionario(quantas, sorte):
    """Junta as palavras de cada assunto aos jeitos gerais de falar: "o encanador" + "não resolveu nada"."""
    coisas, jeitos, tom = {}, {t: [] for t in TONS}, None
    for linha in (AQUI / "palavras.txt").read_text(encoding="utf-8").splitlines():
        if linha.startswith("@") and ": " in linha and linha.split(":")[0][1:].isalpha():
            nome, resto = linha[1:].split(": ", 1); coisas[nome] = [x.strip() for x in resto.split(",")]
        elif linha.startswith("["): tom = linha.strip("[] ")
        elif linha and not linha.startswith("#"): jeitos[tom].append(linha)
    for assunto, nomes in coisas.items():
        for tom in TONS:
            for coisa in nomes:
                for _ in range(quantas):
                    jeito = sorte.choice(jeitos[tom]); f = next(iter(abre(jeito, 1, sorte)))
                    fem = re.match(r"(?:a|as|minha|minhas) ", coisa) is not None
                    f = re.sub(r"\b(ótim|lind|perfeit|maravilhos|péssim|complicad|estranh|chat|nov|antig|pequen)$", lambda m: m[1] + "oa"[fem], f)
                    f = re.sub(r"\b(d|n) @", lambda m: m[1] + ("@" if re.match("[oa]s? ", coisa) else ("e @" if m[1] == "d" else "em @"))[:9], f).replace("nem @", "em @")
                    yield f.replace("@", coisa), (assunto, tom)

ANTES = ["hoje ", "ontem ", "nossa ", "poxa ", "ai ", "eu ", "então ", "olha ", "aquila ", "sabe ", "e ", "mas ", "é que ", "acho que "]
DEPOIS = [" hoje", " ontem", " de novo", " agora", " sabe", " né", " viu", " aqui", " demais", " lá em casa"]
def varia(frase, sorte):
    """Um jeito um pouco diferente de dizer: começo, fim, uma palavra a menos, uma letra trocada."""
    if sorte.random() < .35: frase = sorte.choice(ANTES) + frase
    if sorte.random() < .2: frase += sorte.choice(DEPOIS)
    p = frase.split()
    if len(p) > 3 and sorte.random() < .2: p.pop(sorte.randrange(len(p)))
    if sorte.random() < .12:
        i = sorte.randrange(len(p))
        if len(p[i]) > 4: j = sorte.randrange(1, len(p[i]) - 1); p[i] = p[i][:j] + p[i][j + 1:]
    return " ".join(p)

def junta(listas):
    ini = np.cumsum([0] + [len(x) for x in listas[:-1]])
    return np.concatenate([np.asarray(x) for x in listas]), ini, np.array([len(x) for x in listas], np.float32)

def macio(z):
    e = np.exp(z - z.max(1, keepdims=True)); return e / e.sum(1, keepdims=True)

class Rede:
    def __init__(s, assuntos, r):
        s.p = [r.normal(0, .1, (CAIXAS, LARGURA)), r.normal(0, .2, (LARGURA, MEIO)), np.zeros(MEIO),
               r.normal(0, .1, (MEIO, assuntos)), np.zeros(assuntos), r.normal(0, .1, (MEIO, len(TONS))), np.zeros(len(TONS))]
        s.p = [x.astype(np.float32) for x in s.p]
        s.m = [np.zeros_like(x) for x in s.p]; s.v = [np.zeros_like(x) for x in s.p]; s.t = 0
    def vai(s, listas):
        s.ix, s.ini, s.n = junta(listas)
        E, W, b, A, a, T, t = s.p
        s.x = np.add.reduceat(E[s.ix], s.ini) / np.sqrt(s.n)[:, None]
        s.h = np.maximum(0, s.x @ W + b)
        return macio(s.h @ A + a), macio(s.h @ T + t)
    def aprende(s, listas, ya, yt, passo, r):
        pa, pt = s.vai(listas); k = np.arange(len(ya)); E, W, b, A, a, T, t = s.p
        sol = (r.random(s.h.shape) > .2) / .8  # esquece neurônios ao acaso, para não decorar
        h = s.h * sol; pa = macio(h @ A + a); pt = macio(h @ T + t)
        perda = -np.log(pa[k, ya] + 1e-9).mean() - np.log(pt[k, yt] + 1e-9).mean()
        pa = pa - .05 / pa.shape[1]; pt = pt - .05 / pt.shape[1]; pa[k, ya] -= .95; pt[k, yt] -= .95
        pa /= len(ya); pt /= len(ya)
        gh = (pa @ A.T + pt @ T.T) * sol * (s.h > 0); gx = gh @ W.T / np.sqrt(s.n)[:, None]
        linhas, onde = np.unique(s.ix, return_inverse=True)
        gE = np.zeros((len(linhas), LARGURA), np.float32); np.add.at(gE, onde, np.repeat(gx, s.n.astype(int), 0).astype(np.float32))
        s.t += 1
        for i, g in enumerate([gE, s.x.T @ gh, gh.sum(0), h.T @ pa, pa.sum(0), h.T @ pt, pt.sum(0)]):
            q = linhas if i == 0 else slice(None)
            m = s.m[i][q] = .9 * s.m[i][q] + .1 * g; v = s.v[i][q] = .999 * s.v[i][q] + .001 * g * g
            s.p[i][q] -= passo * m / (1 - .9 ** min(s.t, 999)) / (np.sqrt(v / (1 - .999 ** s.t)) + 1e-7)
        return perda

class Votacao:
    """Cinco redes que começaram de números diferentes: a média delas erra menos e sabe melhor quando está em dúvida."""
    def __init__(s, redes): s.redes = redes
    def vai(s, listas):
        r = [x.vai(listas) for x in s.redes]; return sum(a for a, _ in r) / len(r), sum(t for _, t in r) / len(r)

def prova(rede, assuntos, mostra=True, arquivo="prova.txt"):
    linhas = [x for x in (AQUI / arquivo).read_text(encoding="utf-8").splitlines() if x and not x.startswith("#")]
    frases = [x.split("|")[1] for x in linhas]; pa, pt = rede.vai([pistas(x) for x in frases]); ca = ct = firme = certo = 0
    for l, f, a, t in zip(linhas, frases, pa, pt):
        aceita, tom = l.split("|")[0].split("/"); da, dt = assuntos[a.argmax()], TONS[t.argmax()]
        oka, okt = da in aceita.split(","), dt == tom or "pesquisa" in aceita; ca += oka; ct += okt
        if a.max() >= .6: firme += 1; certo += oka
        if mostra and not (oka and okt): print(f"  {'ok ' if oka else 'ERR'} {'ok ' if okt else 'ERR'} {f} => {da} {a.max():.2f} / {dt} {t.max():.2f}  (era {aceita}/{tom})")
    n = len(linhas); print(f"{arquivo}: assunto {ca} de {n}, tom {ct} de {n}; com certeza (0,6 ou mais) {certo} de {firme}"); return ca, ct

def grava(rede, assuntos):
    """Cada número vira um byte, com uma escala por tabela."""
    o = bytearray(b"AQM2") + struct.pack("<5i", CAIXAS, LARGURA, MEIO, len(assuntos), len(rede.redes))
    nomes = ",".join(assuntos).encode(); o += struct.pack("<i", len(nomes)) + nomes
    for x in (x for um in rede.redes for x in um.p):
        escala = float(np.abs(x).max()) / 127 or 1.0; q = np.clip(np.round(x / escala), -127, 127).astype(np.int8)
        o += struct.pack("<f", escala) + q.tobytes(); x[...] = q * escala
    SAIDA.write_bytes(o); print(f"{SAIDA.name}: {len(o) / 1024:.0f} KB, {sum(x.size for um in rede.redes for x in um.p)} números")

def confere(rede, assuntos):
    """Amostra para MindTest: o celular tem de ler igual ao treino."""
    frases = [x.split("|")[1] for a in ("prova.txt", "prova-final.txt") for x in (AQUI / a).read_text(encoding="utf-8").splitlines() if "|" in x and not x.startswith("#")]
    pa, pt = rede.vai([pistas(x) for x in frases])
    (AQUI.parent / "app/src/test/resources/mente-confere.txt").write_text("".join(f"{f}|{assuntos[a.argmax()]}|{a.max():.3f}|{t.argmax()}|{t.max():.3f}\n" for f, a, t in zip(frases, pa, pt)), encoding="utf-8")

def treina(semente):
    t0 = time.time(); sorte = random.Random(semente); r = np.random.default_rng(semente)
    base = [(f, rot) for rot, rec in receitas() for f in sorted(abre(rec, POR_RECEITA, sorte))]
    base += list(dicionario(JUNTAR, sorte))
    assuntos = sorted({rot[0] for _, rot in base})
    proibidas = {dobra(x.split("|")[1]) for x in (AQUI / "prova.txt").read_text(encoding="utf-8").splitlines() if "|" in x and not x.startswith("#")}
    base = [x for x in base if dobra(x[0]) not in proibidas]
    if semente == SEMENTE: print(f"{len(base)} frases, {len(assuntos)} assuntos")
    ya = np.array([assuntos.index(a) for _, (a, _) in base]); yt = np.array([TONS.index(t) for _, (_, t) in base])
    peso = 1 / np.sqrt(np.bincount(ya * 3 + yt, minlength=len(assuntos) * 3)[ya * 3 + yt]); peso /= peso.sum()
    rede = Rede(len(assuntos), r); passos = VOLTAS * len(base) // LOTE
    for i in range(passos):
        k = r.choice(len(base), LOTE, p=peso)
        frases = [pistas(varia(base[j][0], sorte) if base[j][1][0] != "pesquisa" else base[j][0]) for j in k]
        perda = rede.aprende(frases, ya[k], yt[k], .004 * (1 - i / passos) + 1e-4, r)
        if semente == SEMENTE and i % (passos // 6) == 0: print(f"  {i:5d} de {passos}  erro {perda:.2f}  {time.time() - t0:.0f}s", flush=True)
    return rede, assuntos

def main():
    with multiprocessing.Pool(REDES) as p: feitas = p.map(treina, [SEMENTE + i for i in range(REDES)])
    rede, assuntos = Votacao([x for x, _ in feitas]), feitas[0][1]
    grava(rede, assuntos); confere(rede, assuntos); prova(rede, assuntos); prova(rede, assuntos, False, "prova-final.txt")

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8"); main()
