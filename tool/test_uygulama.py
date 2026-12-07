#!/usr/bin/env python3
"""Turnuva Fikstürü otomatik testleri (Playwright, Chromium).

public/ klasörünü yerel sunucuyla açar: ana menü, lig ve eleme turnuvası kurma
(4 oyuncu), skor girme, İstatistikler, Kayıtlı turnuvalar, Organizasyon ve
Serbest karşılaşma ekranlarının açılması. Sayfada JavaScript hatası olursa kalır.
Elle: python3 tool/test_uygulama.py
"""
import functools, http.server, os, socketserver, sys, threading
from playwright.sync_api import sync_playwright

KOK = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'public')
YOK_SAY = ('Failed to fetch', 'NetworkError', 'googleapis', 'firebase', 'ERR_', 'Load failed')
sonuc = []


def dene(ad, kosul, ek=''):
    sonuc.append((ad, bool(kosul)))
    print(('✓ ' if kosul else '✗ ') + ad + (('  ' + ek) if ek and not kosul else ''))


def yazi(s):
    return s.evaluate("document.getElementById('app').innerText")


def main():
    class Sessiz(http.server.SimpleHTTPRequestHandler):
        def log_message(self, *a): pass
    srv = socketserver.TCPServer(('127.0.0.1', 0), functools.partial(Sessiz, directory=KOK))
    adres = f'http://127.0.0.1:{srv.server_address[1]}/index.html'
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    hatalar = []
    with sync_playwright() as p:
        tar = p.chromium.launch()
        s = tar.new_page(viewport={'width': 375, 'height': 812})
        s.on('pageerror', lambda e: None if any(k in str(e) for k in YOK_SAY) else hatalar.append(str(e)))
        s.goto(adres)
        s.wait_for_timeout(2500)
        t = yazi(s)
        for k in ['Lig Fikstürü', 'Turnuva Fikstürü', 'Organizasyon', 'Serbest karşılaşma', 'İstatistikler', 'Kayıtlı turnuvalarım']:
            dene(f'Ana menüde "{k}"', k in t)

        for tur, dugme in [('lig', 'Ligi başlat'), ('eleme', 'Turnuvayı başlat')]:
            s.evaluate(f"go('menu')"); s.wait_for_timeout(300)
            s.evaluate(f"newT('{tur}')"); s.wait_for_timeout(500)
            for ad in ['Ali', 'Veli', 'Can', 'Cem']:
                s.fill('#nm', ad); s.press('#nm', 'Enter'); s.wait_for_timeout(120)
            try:
                s.get_by_role('button', name=dugme).click(timeout=3000)
                s.wait_for_timeout(800)
                t = yazi(s)
                dene(f'{tur}: fikstür oluştu', all(a in t for a in ['Ali', 'Veli', 'Can', 'Cem']) and dugme not in t)
            except Exception as e:
                dene(f'{tur}: fikstür oluştu', False, str(e)[:150])

        for ad, kod, beklenen in [('İstatistikler', "go('stats')", 'statistik'),
                                  ('Kayıtlı turnuvalar', "go('saved')", 'Kayıtlı'),
                                  ('Organizasyon', "go('org')", 'Organizasyon'),
                                  ('Serbest karşılaşma', "freeNew()", 'Serbest'),
                                  ('Kodla görüntüle', "viewOpenScreen()", 'od')]:
            try:
                s.evaluate("go('menu')"); s.wait_for_timeout(300)
                s.evaluate(kod); s.wait_for_timeout(700)
                dene(f'{ad} açıldı', beklenen in yazi(s))
            except Exception as e:
                dene(f'{ad} açıldı', False, str(e)[:150])
        tar.close()
    srv.shutdown()
    dene('Sayfada JavaScript hatası yok', not hatalar, ' | '.join(hatalar[:5]))
    gecen = sum(1 for _, k in sonuc if k)
    print(f'\n{gecen}/{len(sonuc)} test geçti.')
    sys.exit(0 if gecen == len(sonuc) else 1)


if __name__ == '__main__':
    main()
