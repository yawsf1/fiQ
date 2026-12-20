#!/usr/bin/env python3
"""Draws docs/diagrams/system-design.{svg,html}: every container, data store, queue, outside service, port and tool.
Change it together with docker-compose*.yml and docs/architecture.md.   Usage: python3 scripts/system-diagram.py"""
import html
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / 'docs/diagrams'
INK, SOFT, LINE, BLUE, BAND = '#0c1c36', '#485a77', '#9fb2cc', '#0a5bd3', '#0a3f8f'
ORANGE, GREEN, RED = '#c2410c', '#14704f', '#ab2520'
W, H = 1900, 1500
svg = []
e = html.escape


def text(x, y, s, size=15, weight=400, fill=INK, anchor='start', mono=False):
    family = ' font-family="DejaVu Sans Mono,Consolas,monospace"' if mono else ''
    svg.append(f'<text x="{x}" y="{y}" font-size="{size}" font-weight="{weight}" fill="{fill}" text-anchor="{anchor}"{family}>{e(s)}</text>')


def rect(x, y, w, h, fill='#fff', stroke=LINE, extra=''):
    svg.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="4" fill="{fill}" stroke="{stroke}" {extra}/>')


def card(x, y, w, h, title, lines=(), head=BLUE, ink='#fff', port='', dashed=False):
    rect(x, y, w, h, extra='stroke-dasharray="6 4"' if dashed else '')
    svg.append(f'<path d="M{x} {y + 34}V{y + 4}a4 4 0 0 1 4-4H{x + w - 4}a4 4 0 0 1 4 4V{y + 34}z" fill="{head}"/>')
    text(x + 12, y + 23, title, 16.5, 700, ink)
    if port:
        text(x + w - 12, y + 23, port, 13, 400, ink, 'end', True)
    for i, line in enumerate(lines):
        text(x + 12, y + 56 + i * 20, line, 14, 400, SOFT if not line.startswith('!') else INK) if not line.startswith('!') else text(x + 12, y + 56 + i * 20, line[1:], 14, 700, INK)


def arrow(points, color=BLUE, dashed=False, both=False, width=2):
    d = 'M' + 'L'.join(f'{x} {y}' for x, y in points)
    name = {BLUE: 'blue', ORANGE: 'orange', GREEN: 'green', SOFT: 'soft', RED: 'red'}[color]
    svg.append(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{width}" stroke-linejoin="round" marker-end="url(#{name})"' + (f' marker-start="url(#{name})"' if both else '') + (' stroke-dasharray="7 5"' if dashed else '') + '/>')


def tag(x, y, s, color=BLUE, anchor='middle'):
    w = len(s) * 7.1 + 12
    left = x - w / 2 if anchor == 'middle' else x
    svg.append(f'<rect x="{left}" y="{y - 14}" width="{w}" height="20" rx="3" fill="#f6f9fc"/>')
    text(left + w / 2, y + 1, s, 13, 600, color, 'middle')


def zone(x, y, w, h, title):
    svg.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="4" fill="#ebf1f8" stroke="#d5dfeb"/>')
    text(x + 14, y + 24, title, 14, 700, SOFT)


text(40, 52, 'fiQ : architecture du système', 30, 700)
text(40, 80, 'Tous les conteneurs, données, files, services externes et outils. Chaque service possède ses propres données.', 16, 400, SOFT)

# Clients
card(40, 110, 330, 100, 'Téléphone', ['Application web installable (PWA)', 'Partager un message → fiQ'], '#ffc247', INK)
card(430, 110, 330, 100, 'Navigateur', ['React 19, 4 langues, clair et sombre', 'Cookie de session HttpOnly + CSRF'], '#ffc247', INK)
card(820, 110, 330, 100, 'Système d’une banque ou boutique', ['API Trust, clé par organisation', 'Vérifie un virement avant l’envoi'], '#ffc247', INK)

# Entrance
zone(24, 252, 1380, 190, 'ENTRÉE')
card(40, 290, 232, 130, 'ngrok', ['Tunnel https public', 'pour les téléphones', '(scripts/share.sh)'], SOFT)
card(300, 290, 232, 130, 'web- et gateway-share', ['Copies de web et gateway', 'pour le tunnel, cookies', 'https seulement'], SOFT)
card(560, 290, 250, 130, 'web', ['!nginx', 'Sert React, en-têtes CSP', 'Seul port ouvert : 8088'], BLUE, port=':8088')
card(838, 290, 290, 130, 'gateway', ['!Spring Cloud Gateway', 'Sessions, CSRF, limites de débit', 'Signe un jeton de 60 s (JWT)'], BAND, port=':8080')
card(1156, 290, 232, 130, 'Redis 7', ['!Sessions, compteurs,', '!caches', 'aussi lu par les autres services'], GREEN, port=':6379')
arrow([(205, 210), (205, 290)], BLUE)
arrow([(660, 210), (660, 290)], BLUE)
arrow([(985, 210), (985, 250), (740, 250), (740, 290)], BLUE)
tag(985, 238, 'clé API', BLUE)
arrow([(272, 355), (300, 355)], BLUE)
arrow([(810, 355), (838, 355)], BLUE)
arrow([(1128, 355), (1156, 355)], GREEN, both=True)

# Services
zone(24, 500, 1380, 260, '')
text(152, 524, 'SERVICES MÉTIER', 14, 700, SOFT)
text(378, 524, 'Java 21, Spring Boot 4', 14, 700, SOFT)
text(830, 540, 'Réseau interne fermé', 14, 700, SOFT)
X = {}
services = [
    ('identity', ['!Qui êtes-vous ?', 'Comptes, mots de passe', 'Argon2id, OIDC, liens', 'à usage unique', 'Blocage après échecs']),
    ('account', ['!Avec qui ?', 'Profils, familles,', 'organisations et rôles', 'Offres et paiements', 'simulés']),
    ('submission', ['!Est-ce une arnaque ?', 'Règles + modèle propre', 'Tesseract (images)', 'Liens suivis sans danger', 'IA seulement si doute']),
    ('intelligence', ['!Déjà vu ailleurs ?', 'Signalements anonymisés', 'Campagnes, réputation', 'Modération, radar', 'Bibliothèque d’arnaques']),
    ('trust', ['!Faut-il payer ?', 'API des banques', 'Clés, quotas, audit', 'Paiements multi-banques', 'Alertes']),
    ('protection', ['!Que faire ensuite ?', 'Premiers secours', 'Preuves, étapes', 'Notifications, e-mails', '4 langues']),
]
for i, (name, lines) in enumerate(services):
    x = 40 + i * 226
    X[name] = x
    card(x, 556, 206, 180, name, lines, BLUE, port=':8080')
c = lambda n, k=0.5: X[n] + 206 * k
svg.append(f'<path d="M416 420V474" stroke="{BLUE}" stroke-width="2" stroke-dasharray="7 5"/>')
svg.append(f'<path d="M983 420V474" stroke="{BLUE}" stroke-width="2"/>')
svg.append(f'<path d="M{c("identity")} 474H{c("protection")}" stroke="{BLUE}" stroke-width="2"/>')
for n in X:
    arrow([(c(n), 474), (c(n), 556)], BLUE)
tag(700, 478, 'HTTP + jeton signé de 60 s', BLUE)
arrow([(X['submission'] + 206, 600), (X['intelligence'], 600)], BLUE)
arrow([(X['trust'], 600), (X['intelligence'] + 206, 600)], BLUE)
arrow([(X['submission'], 600), (X['account'] + 206, 600)], BLUE)
arrow([(c('trust', .25), 736), (c('trust', .25), 750), (c('account', .75), 750), (c('account', .75), 736)], BLUE)
tag((c('trust', .25) + c('account', .75)) / 2, 754, 'droits de l’offre', BLUE)

# Events, then data: the lines to PostgreSQL pass behind RabbitMQ.
zone(24, 816, 1380, 130, '')
text(200, 840, 'ÉVÉNEMENTS', 14, 700, SOFT)
zone(24, 996, 1380, 170, 'DONNÉES')
for n in X:
    svg.append(f'<path d="M{c(n, .72)} 736V1034" stroke="{GREEN}" stroke-width="2" marker-end="url(#green)"/>')
for n in X:
    arrow([(c(n, .4), 742), (c(n, .4), 852)], ORANGE, both=True)
rect(40, 852, 1348, 78, '#fff3ea', ORANGE)
text(56, 884, 'RabbitMQ 4.4', 18, 700, ORANGE)
text(56, 908, 'échange durable fiq.events', 14, 400, SOFT)
text(330, 884, 'Outbox : l’événement est écrit dans la même transaction que la donnée.   Inbox : traité une seule fois.', 14.5)
text(330, 908, '3 essais, puis file « lettres mortes » (.dlq) visible dans le tableau de bord.   12 files, 11 types d’événements.', 14.5, 400, SOFT)
rect(40, 1034, 1348, 116, '#eaf6f0', GREEN)
text(56, 1140, 'PostgreSQL 17 + pgvector : une base, un schéma, un rôle et un historique Flyway par service. Aucune clé étrangère entre services.', 14.5, 600, GREEN)
tables = {'identity': ['users, one_time_token', 'oauth, security_event'], 'account': ['profile, family, plan', 'organization, payment'], 'submission': ['submission, ai_call', 'pending_media, usage'], 'intelligence': ['report, campaign, indicator', 'known_scam (vecteurs)'], 'trust': ['api_key, trust_check', 'payment_alert, quota'], 'protection': ['incident, evidence', 'notification']}
for n, rows in tables.items():
    rect(X[n], 1042, 206, 74, '#fff', '#a9d3c0')
    text(X[n] + 10, 1061, 'schéma ' + n, 13.5, 700)
    for i, r in enumerate(rows):
        text(X[n] + 10, 1081 + i * 18, r, 12.6, 400, SOFT)

# Outside
zone(1462, 252, 414, 690, 'SERVICES EXTERNES')
card(1480, 290, 378, 82, 'Google (OIDC)', ['Connexion, adresse vérifiée exigée'], SOFT)
card(1480, 392, 378, 104, 'Groq, puis OpenRouter', ['gpt-oss-20b, Whisper (notes vocales)', 'Disjoncteur, 12 s maximum, cache 24 h'], SOFT)
card(1480, 516, 378, 82, 'Google Safe Browsing', ['Reçoit 4 octets d’empreinte, jamais le lien'], SOFT)
card(1480, 618, 378, 82, 'Sites signalés', ['En-têtes seulement, adresses internes refusées'], SOFT)
card(1480, 720, 378, 82, 'Embeddings externes', ['Facultatif : fiQ a les siens'], SOFT, dashed=True)
card(1480, 822, 378, 104, 'E-mail', ['Démonstration : Mailpit (boîte locale)', 'Réel : tout serveur SMTP'], SOFT, port=':8025')
arrow([(1070, 290), (1070, 270), (1432, 270), (1432, 331), (1480, 331)], RED, dashed=True)
svg.append(f'<path d="M{c("submission", .78)} 556V518H1446V659" fill="none" stroke="{RED}" stroke-width="2" stroke-dasharray="7 5"/>')
arrow([(1446, 518), (1446, 444), (1480, 444)], RED, dashed=True)
arrow([(1446, 557), (1480, 557)], RED, dashed=True)
arrow([(1446, 659), (1480, 659)], RED, dashed=True)
svg.append(f'<path d="M{c("intelligence", .85)} 736V782H1432" fill="none" stroke="{RED}" stroke-width="2" stroke-dasharray="7 5"/>')
arrow([(1432, 782), (1456, 782), (1456, 761), (1480, 761)], RED, dashed=True)
arrow([(X['protection'] + 206, 690), (1424, 690), (1424, 874), (1480, 874)], RED, dashed=True)

# Watching
zone(24, 1200, 1380, 150, 'OBSERVABILITÉ  ·  profil « monitoring »')
card(40, 1238, 430, 94, 'Prometheus', ['Lit /actuator/prometheus des 7 services', 'et RabbitMQ, toutes les 15 s, règles d’alerte'], BAND, port=':9090')
card(499, 1238, 430, 94, 'Grafana', ['Tableaux de bord prêts', 'à partir de Prometheus'], BAND, port=':3000')
card(958, 1238, 430, 94, 'Jaeger', ['Traces OpenTelemetry (OTLP)', 'un identifiant suit l’action entre services'], BAND, port=':16686')
arrow([(499, 1290), (470, 1290)], SOFT)
svg.append(f'<path d="M24 690H12V1290H34" fill="none" stroke="{SOFT}" stroke-width="2" stroke-dasharray="3 4" marker-end="url(#soft)"/>')
svg.append(f'<path d="M1404 700H1414V1290H1394" fill="none" stroke="{SOFT}" stroke-width="2" stroke-dasharray="3 4" marker-end="url(#soft)"/>')

# Tools
zone(1462, 996, 414, 354, 'OUTILS')
tools = [('Conteneurs', 'Docker, Docker Compose'), ('Construction', 'Maven, Vite 8, TypeScript'), ('Interface', 'Tailwind 4, Radix, React Query, i18next'), ('Contrats', 'OpenAPI → types TypeScript'), ('Tests', 'JUnit, Vitest, Playwright, axe'), ('Qualité', 'Spotless, Oxlint, Prettier'), ('Sécurité', 'Trivy : failles, secrets, réglages'), ('Base', 'Flyway'), ('Résilience', 'Resilience4j'), ('Intégration', 'Jenkins (:8090)')]
for i, (k, v) in enumerate(tools):
    y = 1048 + i * 31
    text(1480, y, k, 14, 700)
    text(1582, y, v, 14, 400, SOFT)

# Legend
legend = [(BLUE, False, 'appel HTTP'), (ORANGE, False, 'événement'), (GREEN, False, 'données'), (RED, True, 'vers l’extérieur'), (SOFT, True, 'métriques et traces')]
x = 40
for color, dashed, name in legend:
    svg.append(f'<path d="M{x} 1404H{x + 46}" stroke="{color}" stroke-width="3"' + (' stroke-dasharray="7 5"' if dashed else '') + '/>')
    text(x + 56, 1409, name, 15)
    x += 100 + len(name) * 9
text(40, 1450, 'Chaque service fiQ : sans root, système de fichiers en lecture seule, aucune capacité Linux, mémoire limitée, contrôle de santé.', 15, 400, SOFT)

markers = ''.join(f'<marker id="{n}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse"><path d="M0 0 10 5 0 10z" fill="{col}"/></marker>' for n, col in (('blue', BLUE), ('orange', ORANGE), ('green', GREEN), ('soft', SOFT), ('red', RED)))
drawing = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H - 20}" width="{W}" height="{H - 20}" font-family="Segoe UI,Helvetica,Arial,sans-serif" role="img" aria-label="Architecture du système fiQ"><defs>{markers}</defs><rect width="{W}" height="{H}" fill="#f6f9fc"/>{"".join(svg)}</svg>'
OUT.mkdir(parents=True, exist_ok=True)
(OUT / 'system-design.svg').write_text(drawing)
page = '<!doctype html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>fiQ : architecture du système</title><style>body{margin:0;background:#f6f9fc}svg{display:block;width:100%;max-width:1900px;height:auto;margin:auto}@media(max-width:1000px){svg{width:1300px}}@page{size:A3 landscape;margin:8mm}</style></head><body>' + drawing + '</body></html>'
(OUT / 'system-design.html').write_text(page)
