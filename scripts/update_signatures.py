#!/usr/bin/env python3
"""Atualiza signatures/db.json com domínios de golpe que miram o Brasil.

Fontes públicas: Phishing.Database (domínios ativos), OpenPhish (feed gratuito) e
URLhaus (hosts de malware). Só entram domínios que imitam marcas brasileiras ou
terminam em .br, para a base ficar pequena e útil no celular.
Uso: python3 scripts/update_signatures.py [arquivo_local_de_dominios ...]
"""
import datetime
import json
import re
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DB_FILES = [ROOT / "signatures/db.json", ROOT / "app/src/main/assets/signatures.json"]
SOURCES = [
    "https://raw.githubusercontent.com/Phishing-Database/Phishing.Database/master/phishing-domains-ACTIVE.txt",
    "https://openphish.com/feed.txt",
    "https://urlhaus.abuse.ch/downloads/hostfile/",
]
LIMIT = 15000

BRANDS = {
    "nubank": "Nubank", "itau": "Itaú", "bradesco": "Bradesco", "caixa": "Caixa", "santander": "Santander",
    "bancodobrasil": "Banco do Brasil", "mercadopago": "Mercado Pago", "mercadolivre": "Mercado Livre",
    "picpay": "PicPay", "bancointer": "Inter", "correios": "Correios", "receitafederal": "Receita Federal",
    "detran": "Detran", "serasa": "Serasa", "govbr": "gov.br", "gov-br": "gov.br", "shopee": "Shopee",
    "magalu": "Magalu", "magazineluiza": "Magalu", "americanas": "Americanas", "casasbahia": "Casas Bahia",
    "sicoob": "Sicoob", "sicredi": "Sicredi", "banrisul": "Banrisul", "c6bank": "C6 Bank", "pagbank": "PagBank",
    "pagseguro": "PagSeguro", "fgts": "FGTS", "inss": "INSS", "caixatem": "Caixa Tem", "bolsafamilia": "Bolsa Família",
    "nubankk": "Nubank", "itaucard": "Itaú", "cpf": "Receita Federal", "pix": "Pix",
}
OFFICIAL = (
    "nubank.com.br", "nu.com.br", "itau.com.br", "bradesco.com.br", "caixa.gov.br", "santander.com.br", "bb.com.br",
    "mercadopago.com.br", "mercadolivre.com.br", "picpay.com", "bancointer.com.br", "correios.com.br", "gov.br",
    "serasa.com.br", "shopee.com.br", "magazineluiza.com.br", "magalu.com", "americanas.com.br", "casasbahia.com.br",
    "sicoob.com.br", "sicredi.com.br", "banrisul.com.br", "c6bank.com.br", "pagbank.com.br", "pagseguro.uol.com.br",
)
DOMAIN = re.compile(r"^(?=.{4,253}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,24}$")


def fetch(url):
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "VSSGuard-signatures/1.0"})
        with urllib.request.urlopen(req, timeout=60) as r:
            return r.read().decode("utf-8", "ignore").splitlines()
    except Exception as e:  # uma fonte fora do ar não impede as outras
        print(f"aviso: {url}: {e}", file=sys.stderr)
        return []


def host_of(line):
    line = line.strip().lower()
    if not line or line.startswith("#"):
        return None
    if line.startswith(("127.0.0.1", "0.0.0.0")):
        parts = line.split()
        line = parts[1] if len(parts) > 1 else ""
    line = re.sub(r"^[a-z]+://", "", line).split("/")[0].split("?")[0].split(":")[0].strip(".")
    if line.startswith("www."):
        line = line[4:]
    return line if DOMAIN.match(line) else None


def classify(host):
    if any(host == o or host.endswith("." + o) for o in OFFICIAL):
        return None
    flat = host.replace("-", "").replace(".", "")
    for key, brand in BRANDS.items():
        k = key.replace("-", "")
        # palavras curtas só contam como pedaço do nome, para não pegar "inspire" em "inss"
        if len(k) <= 4:
            if re.search(rf"(^|[.-]){re.escape(key)}([.-]|$)", host):
                return f"Golpe imitando {brand}"
        elif k in flat:
            return f"Golpe imitando {brand}"
    if host.endswith(".br"):
        return "Phishing hospedado no Brasil"
    return None


def main():
    if "--summary" in sys.argv:
        db = json.loads(DB_FILES[0].read_text())
        print(f"v{db['version']}, {len(db.get('domains', {}))} domínios")
        return
    lines = []
    for src in SOURCES:
        lines += fetch(src)
    for local in sys.argv[1:]:
        lines += Path(local).read_text(errors="ignore").splitlines()
    found = {}
    for line in lines:
        h = host_of(line)
        if h and h not in found:
            label = classify(h)
            if label:
                found[h] = label
    # marcas primeiro, depois .br; ordem alfabética para o diff ficar estável
    ranked = sorted(found.items(), key=lambda kv: (kv[1] == "Phishing hospedado no Brasil", kv[0]))[:LIMIT]
    domains = dict(sorted(ranked))
    print(f"{len(domains)} domínios")

    db = json.loads(DB_FILES[0].read_text())
    if db.get("domains") == domains:
        print("sem mudanças")
        return
    db["domains"] = domains
    db["version"] = int(db.get("version", 1)) + 1
    db["updated"] = datetime.date.today().isoformat()
    text = json.dumps(db, ensure_ascii=False, indent=1, sort_keys=False) + "\n"
    for f in DB_FILES:
        f.write_text(text)
    print(f"base v{db['version']}")


if __name__ == "__main__":
    main()
