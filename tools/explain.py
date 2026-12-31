#!/usr/bin/env python3
"""Draws the explaining pictures of the README: python3 tools/explain.py

One idea per picture, left "before" and right "after", or steps from left to right. Few words, large enough to read on
a phone. The drawing part is the same in the three StreamCore repositories; the pictures of this app are at the end.
"""
from html import escape
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "docs/diagrams/tour"
BG, PANEL, EDGE, CARD, MINT, TEXT, SOFT, GOLD, RED = "#0c1917", "#192c28", "#36584f", "#23463b", "#a1e8c1", "#f2faf6", "#c0d3ca", "#ffde99", "#f09a8c"
SKY = {"blue": ("#295170", "#8fd2dd", "#11384c"), "pink": ("#6b3558", "#f2b5cf", "#3d1c33"), "gold": ("#7a5626", "#f3cf8a", "#46300f"),
       "ice": ("#3b4a6b", "#d8e6f7", "#1f2942"), "green": ("#2c5f49", "#9fdcb4", "#143527"), "rust": ("#7a3d2a", "#f0a988", "#43200f")}


class Picture:
    def __init__(self, title, text, height=298, width=720):
        self.w, self.h, self.parts = width, height, []
        self.head = (f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" role="img" aria-labelledby="title description">\n'
                     f'<title id="title">{escape(title)}</title>\n<desc id="description">{escape(text)}</desc>\n'
                     f'<rect width="{width}" height="{height}" rx="22" fill="{BG}"/>\n<g font-family="Arial, Liberation Sans, sans-serif">\n')

    def add(self, part):
        self.parts.append(part)
        return self

    def text(self, x, y, value, size=22, color=TEXT, bold=True, anchor="middle"):
        return self.add(f'<text x="{x:g}" y="{y:g}" font-size="{size}" fill="{color}"{" font-weight=\"700\"" if bold else ""} text-anchor="{anchor}">{escape(value)}</text>')

    def lines(self, x, y, values, size=20, color=SOFT, bold=False, anchor="middle", step=None):
        for i, value in enumerate(values):
            self.text(x, y + i * (step or size * 1.35), value, size, color, bold, anchor)
        return self

    def rect(self, x, y, w, h, r=14, fill=PANEL, stroke=EDGE, width=1, dash=False):
        return self.add(f'<rect x="{x:g}" y="{y:g}" width="{w:g}" height="{h:g}" rx="{r}" fill="{fill}" stroke="{stroke}" stroke-width="{width}"{" stroke-dasharray=\"7 6\"" if dash else ""}/>')

    def path(self, d, color=MINT, width=5, fill="none", dash=False):
        return self.add(f'<path d="{d}" fill="{fill}" stroke="{color}" stroke-width="{width}" stroke-linecap="round" stroke-linejoin="round"{" stroke-dasharray=\"2 9\"" if dash else ""}/>')

    def arrow(self, x, y, length=42, color=MINT):
        return self.path(f"M{x:g} {y:g}h{length:g}m-16 -16l16 16l-16 16", color, 6)

    def both(self, x, y, length, color=MINT, dash=False):
        self.path(f"M{x:g} {y:g}h{length:g}", color, 4, dash=dash)
        return self.path(f"M{x + 11:g} {y - 11:g}l-11 11l11 11M{x + length - 11:g} {y - 11:g}l11 11l-11 11", color, 4)

    def two(self, left, right, split=(18, 302, 395, 307), top=68, bottom=20):
        """The frame of every "before and after": two panels with an arrow between them."""
        a, aw, b, bw = split
        self.text(a + aw / 2, 48, left, 28, SOFT).text(b + bw / 2, 48, right, 28, MINT)
        self.rect(a, top, aw, self.h - top - bottom).rect(b, top, bw, self.h - top - bottom)
        gap = b - a - aw
        return self.arrow(a + aw + gap / 2 - 20, top + (self.h - top - bottom) / 2, 40)

    def poster(self, x, y, w, h, color="blue", number=None, missing=False):
        if missing:
            self.rect(x, y, w, h, 9, "none", SOFT, 2, True)
            return self.text(x + w / 2, y + h / 2 + 10, "?", 30, SOFT)
        sky, light, dark = SKY[color]
        self.add(f'<svg x="{x:g}" y="{y:g}" width="{w:g}" height="{h:g}" viewBox="0 0 100 140" preserveAspectRatio="none"><rect width="100" height="140" rx="9" fill="{sky}"/>'
                 f'<circle cx="68" cy="38" r="19" fill="{GOLD}"/><path d="M0 81L37 28L69 80L88 58L100 82V126H0Z" fill="{light}"/>'
                 f'<path d="M0 68L29 90L68 62L100 99V132Q100 140 92 140H8Q0 140 0 132Z" fill="{dark}"/></svg>')
        if number is not None:
            self.add(f'<circle cx="{x + 15:g}" cy="{y + 15:g}" r="14" fill="{BG}"/>').text(x + 15, y + 21, str(number), 17)
        return self

    def phone(self, x, y, w, h, edge=MINT):
        self.rect(x, y, w, h, 16, "#0a1311", edge, 3)
        return self.rect(x + w / 2 - 12, y + 7, 24, 4, 2, edge, "none", 0)

    def heart(self, x, y, s=1.0, color="#4be39a"):
        return self.add(f'<path transform="translate({x:g} {y:g}) scale({s:g})" d="M0 12C-22 -2 -15 -17 -6 -15C-2 -14 0 -10 0 -8C0 -10 2 -14 6 -15C15 -17 22 -2 0 12Z" fill="{color}"/>')

    def check(self, x, y, s=1.0, color=MINT):
        return self.path(f"M{x - 8 * s:g} {y:g}l{6 * s:g} {6 * s:g}l{11 * s:g} {-13 * s:g}", color, 4 * s)

    def cross(self, x, y, s=1.0, color=RED):
        return self.path(f"M{x - 6 * s:g} {y - 6 * s:g}l{12 * s:g} {12 * s:g}m0 {-12 * s:g}l{-12 * s:g} {12 * s:g}", color, 4 * s)

    def pill(self, x, y, w, value, fill=CARD, stroke=MINT, color=TEXT, size=19, h=36, dash=False):
        return self.rect(x, y, w, h, h // 2, fill, stroke, 2, dash).text(x + w / 2, y + h / 2 + size * .36, value, size, color)

    def box(self, x, y, w, h, title, values=(), own=True, dash=False, size=19):
        self.rect(x, y, w, h, 14, CARD if own else PANEL, MINT if own else EDGE, 2, dash)
        self.text(x + w / 2, y + 32, title, 22)
        return self.lines(x + w / 2, y + 62, values, size)

    def steps(self, items, top=68, bottom=20):
        """Three steps with a number, a title, a drawing (called with the middle and the top) and one line."""
        w = (self.w - 36 - 2 * 38) / 3
        for i, (title, draw, line) in enumerate(items):
            x = 18 + i * (w + 38)
            self.rect(x, top, w, self.h - top - bottom)
            self.text(x + w / 2, 46, f"{i + 1}. {title}", 24, MINT if i == 2 else SOFT)
            draw(self, x + w / 2, top + 18)
            self.lines(x + w / 2, self.h - bottom - 14 - 25 * (len(line) - 1), line, 19, TEXT, step=25)
            if i < 2:
                self.path(f"M{x + w + 11:g} {top + (self.h - top - bottom) / 2 - 11:g}l12 11l-12 11", MINT, 5)
        return self

    def save(self, name):
        OUT.mkdir(parents=True, exist_ok=True)
        (OUT / f"{name}.svg").write_text(self.head + "\n".join(self.parts) + "\n</g>\n</svg>\n", encoding="utf-8")


def start(name, title, text, a, b, c):
    """The same three steps to begin with in every app."""
    def app(p, x, y): p.phone(x - 38, y, 76, 126).path(f"M{x:g} {y + 38:g}v44m-16 -16l16 16l16 -16", MINT, 6)
    def link(p, x, y): p.phone(x - 78, y + 12, 60, 102).phone(x + 18, y + 12, 60, 102, GOLD).both(x - 14, y + 63, 28)
    def done(p, x, y): p.phone(x - 38, y, 76, 126).poster(x - 26, y + 22, 52, 72, "blue").check(x, y + 110)
    Picture(title, text, 306).steps([(a[0], app, a[1:]), (b[0], link, b[1:]), (c[0], done, c[1:])]).save(name)


def versions(name, title, text, build, signed, you):
    def test(p, x, y): p.rect(x - 60, y + 14, 120, 92, 10, BG, EDGE).lines(x - 42, y + 44, ["✓ tests", "✓ scan", "✓ e2e"], 18, MINT, anchor="start", step=25)
    def key(p, x, y): p.add(f'<circle cx="{x - 24:g}" cy="{y + 58:g}" r="24" fill="none" stroke="{GOLD}" stroke-width="8"/>').path(f"M{x:g} {y + 58:g}h52m-14 0v18m-16 -18v13", GOLD, 8)
    def get(p, x, y): p.phone(x - 38, y - 4, 76, 120).path(f"M{x:g} {y + 32:g}v44m-16 -16l16 16l16 -16", MINT, 6)
    Picture(title, text, 306).steps([(build[0], test, build[1:]), (signed[0], key, signed[1:]), (you[0], get, you[1:])]).save(name)


def once(name):
    p = Picture("Find once, use it on every device", "One device knows the film. After one press the other devices show the same poster and story.", 306).two("One device knows it", "All of them do", (18, 260, 354, 348))
    p.phone(40, 84, 94, 180).poster(55, 104, 64, 90, "blue").pill(46, 214, 82, "Sync", MINT, MINT, BG, 18, 34)
    p.phone(162, 84, 94, 180, EDGE).poster(177, 104, 64, 90, missing=True)
    for i in range(3): p.phone(372 + i * 110, 84, 94, 180).poster(387 + i * 110, 104, 64, 90, "blue").check(419 + i * 110, 230, 1.3)
    p.save(name)


def pair(name):
    def touch(q, x, y): q.phone(x - 62, y + 4, 56, 104).phone(x + 6, y + 4, 56, 104, GOLD).path(f"M{x - 34:g} {y + 44:g}q10 12 0 24m62 -24q-10 12 0 24", MINT, 4)
    def key(q, x, y): q.phone(x - 78, y + 4, 56, 104).phone(x + 22, y + 4, 56, 104, GOLD).both(x - 16, y + 56, 32).check(x - 50, y + 58).check(x + 50, y + 58)
    def lock(q, x, y): q.rect(x - 34, y + 48, 68, 54, 10, CARD, MINT, 4).path(f"M{x - 20:g} {y + 46:g}v-14a20 20 0 0 1 40 0v14", MINT, 6).add(f'<circle cx="{x:g}" cy="{y + 74:g}" r="7" fill="{MINT}"/>')
    Picture("Pair by touch or one scan", "Hold two devices together or scan one code. They remember each other's key. From then on the connection is encrypted.", 306).steps([("Touch or scan", touch, ["back to back,", "or one code"]), ("Trust", key, ["they keep each", "other's key"]), ("Connected", lock, ["encrypted, on", "your own Wi-Fi"])]).save(name)


def swipe(name):
    p = Picture("Everyone swipes, one film wins", "Three people like the same film on their own device. The devices talk directly and show the match at once.", 306).two("Everyone swipes", "A match, at once", (18, 350, 430, 272))
    for i, who in enumerate(("You", "Kelly", "Sam")):
        x = 34 + i * 112
        p.phone(x, 84, 94, 148).poster(x + 15, 102, 64, 84, "rust").heart(x + 47, 210, 1.1).text(x + 47, 262, who, 19)
    p.rect(486, 84, 160, 186, 14, CARD, MINT, 3).poster(526, 98, 80, 104, "rust").heart(546, 236, 1.2).text(566, 244, "Match", 23, MINT, anchor="start").save(name)


def away(name):
    def wait(q, x, y): q.phone(x - 78, y + 4, 56, 104).phone(x + 22, y + 4, 56, 104, EDGE).text(x + 50, y + 64, "z z", 20, SOFT).text(x - 50, y + 64, "1", 26, GOLD)
    def back(q, x, y): q.phone(x - 78, y + 4, 56, 104).phone(x + 22, y + 4, 56, 104).arrow(x - 18, y + 56, 34).text(x - 50, y + 64, "1", 26, GOLD)
    def done(q, x, y): q.phone(x - 78, y + 4, 56, 104).phone(x + 22, y + 4, 56, 104).check(x - 50, y + 56, 1.3).check(x + 50, y + 56, 1.3)
    Picture("A device that is away gets it later", "The request waits on your device, is sent when the other device returns, and is done when that device confirms.", 306).steps([("Away", wait, ["the request waits", "on your device"]), ("Back", back, ["sent as soon as", "both are active"]), ("Confirmed", done, ["done only when", "it was applied"])]).save(name)


def first(name):
    p = Picture("A question goes first", "Before, the question Watch here waited behind a long synchronization. Now it goes first and the synchronization goes on after it.", 330)
    p.two("Before", "Now")
    def pile(x, y, w, label):
        p.rect(x, y, w, 40, 10, CARD).text(x + w / 2, y + 27, label, 18, SOFT, False)
    def ask(x, y, w):
        p.rect(x, y, w, 46, 12, GOLD, GOLD).path(f"M{x + 20:g} {y + 13:g}l16 10l-16 10z", BG, 3, BG).text(x + w / 2 + 14, y + 31, "Watch here?", 21, BG)
    for i in range(3): pile(42, 88 + i * 50, 254, "synchronization")
    ask(42, 242, 254)
    ask(419, 88, 259)
    for i in range(3): pile(419, 146 + i * 50, 259, "synchronization")
    p.save(name)


def privacy(name):
    p = Picture("What is shared and what is not", "Shared: film recognition, description and artwork, only for a film that both devices have. Never shared: addresses, passwords, profiles and history.", 336).two("Shared, encrypted", "Never shared", (18, 300, 382, 320))
    for i, v in enumerate(("Which film it is", "Description", "Poster and picture")): p.pill(40, 90 + i * 50, 256, v, size=19).check(62, 109 + i * 50, .9)
    p.lines(168, 264, ["Only for a film that", "both devices have"], 19, SOFT)
    for i, v in enumerate(("Stream addresses", "Passwords", "Profiles", "Viewing history")): p.pill(414, 86 + i * 54, 256, v, PANEL, RED, size=19).cross(438, 104 + i * 54, .9)
    p.save(name)


def flow(name):
    p = Picture("Who decides what", "On both devices StreamCore talks to Mesh. The two Mesh apps talk over your own Wi-Fi. StreamCore decides what is applied.", 350)
    p.text(155, 44, "Your phone", 24, SOFT).text(565, 44, "Your tablet", 24, SOFT)
    for x in (18, 428):
        p.rect(x, 62, 274, 230).box(x + 18, 78, 238, 84, "StreamCore", ["catalog and decisions"], size=18).box(x + 18, 196, 238, 80, "Mesh", ["keys, queue, delivery"], size=18)
        p.path(f"M{x + 137} 168v22m-7 -7l7 7l7 -7m-14 -8l7 -7l7 7", MINT, 4)
    p.both(300, 236, 120, GOLD).text(360, 210, "Wi-Fi", 20, GOLD).text(360, 328, "No server in between. A choice you made yourself always wins.", 20, SOFT, False).save(name)


def watch(name):
    def small(q, x, y): q.phone(x - 38, y, 76, 126).poster(x - 26, y + 22, 52, 72, "blue").rect(x - 26, y + 104, 52, 7, 3, PANEL, EDGE).rect(x - 26, y + 104, 24, 7, 3, MINT, "none", 0)
    def ask(q, x, y): q.rect(x - 84, y + 8, 168, 108, 14, "#0a1311", GOLD, 3).poster(x - 72, y + 24, 46, 64, "blue").pill(x - 16, y + 28, 88, "Yes", MINT, MINT, BG, 17, 32).pill(x - 16, y + 68, 88, "No", PANEL, EDGE, size=17, h=32)
    def play(q, x, y): q.rect(x - 84, y + 8, 168, 108, 14, CARD, MINT, 3).path(f"M{x - 14:g} {y + 34:g}v44l38 -22z", MINT, 3, MINT).rect(x - 66, y + 96, 132, 7, 3, PANEL, EDGE).rect(x - 66, y + 96, 60, 7, 3, MINT, "none", 0)
    Picture("From one device to the other", "You send a film from your phone, the tablet asks whether to watch, and the film goes on where you were.", 306).steps([("Send", small, ["Three dots,", "choose a device"]), ("Watch here?", ask, ["The tablet asks,", "you decide"]), ("Continue", play, ["At the minute", "where you were"])]).save(name)


def share(name):
    def mine(q, x, y):
        for i in range(3): q.poster(x - 80 + i * 56, y + 18, 48, 66, list(SKY)[i]).text(x - 56 + i * 56, y + 112, str(i + 1), 20, MINT)
    def ask(q, x, y): q.rect(x - 84, y + 8, 168, 108, 14, "#0a1311", GOLD, 3).text(x, y + 44, "Join in?", 22).pill(x - 74, y + 66, 68, "Yes", MINT, MINT, BG, 17, 32).pill(x + 6, y + 66, 68, "No", PANEL, EDGE, size=17, h=32)
    def same(q, x, y): q.phone(x - 78, y + 8, 62, 110).phone(x + 16, y + 8, 62, 110)
    def both(q, x, y):
        same(q, x, y)
        for side in (-70, 24):
            for i in range(3): q.poster(x + side, y + 24 + i * 29, 18, 24, list(SKY)[i]).rect(x + side + 24, y + 33 + i * 29, 22, 5, 2, SOFT, "none", 0)
        q.check(x, y + 66)
    Picture("One order for the whole house", "You put the films of a series in your own order, the others are asked once, and everyone who joins sees the same.", 306).steps([("Your order", mine, ["Add, leave out,", "drag"]), ("Asked once", ask, ["Everyone decides", "for themselves"]), ("The same list", both, ["Change it here,", "see it there"])]).save(name)


def roadmap(name):
    p = Picture("Where Mesh is going", "Now: movies, swiping, pairing. Next: series and sharing without a button. Later: dividing lookups and reaching devices away from home.", 270)
    for i, (head, rows) in enumerate((("Now · v0.8.1", ("Share a movie", "Swipe together", "Pair by touch", "Signed release")), ("Next", ("Tests on", "real phones", "Series", "Without a button")), ("Later", ("Divide lookups", "Away from home", "Shared evidence", "")))):
        x = 18 + i * 234
        p.text(x + 108, 46, head, 25, (MINT, TEXT, SOFT)[i]).rect(x, 66, 216, 184, 14, CARD if i == 0 else PANEL, (MINT, EDGE, EDGE)[i], 2, i == 2).lines(x + 108, 104, rows, 19, TEXT if i < 2 else SOFT, step=32)
        if i < 2: p.path(f"M{x + 220:g} 147l9 11l-9 11", MINT, 4)
    p.save(name)


watch("watch"); share("share")
once("once"); pair("pair"); swipe("swipe"); away("away"); first("first"); privacy("privacy"); flow("flow"); roadmap("roadmap")
start("start", "Three steps to connected devices", "Install Mesh next to StreamCore on every device, pair them once, and press synchronize on a film.", ("Install", "On every device,", "with StreamCore"), ("Pair", "Touch, or", "scan one code"), ("Share", "Press sync", "on a film"))
versions("versions", "How a version reaches you", "Every change is tested, then signed after the owner approves, and then offered as a download that updates the installed app.", ("Tested", "Test build", "from develop"), ("Signed", "After approval", "by the owner"), ("Yours", "Updates your", "installed app"))
