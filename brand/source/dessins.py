"""Dessine l'icône, l'emblème et les illustrations de Guidoigt : une seule source pour l'application (res/drawable) et pour brand/ (SVG).

    python3 brand/source/dessins.py
"""
import pathlib

RACINE = pathlib.Path(__file__).resolve().parents[2]
RES = RACINE / "app/src/main/res/drawable"
BRAND = RACINE / "brand"

PAPIER, ENCRE, SAPIN, CORAIL, MENTHE, PECHE, CREME, BLANC = "#FBF6EC", "#12332B", "#1B6B50", "#FF7A45", "#CFE6DA", "#FFD9C7", "#FFF3E6", "#FFFFFF"

# La main : le bout du doigt est en (0,0)
MAIN = "M-5.6,5.6 a5.6,5.6 0 0 1 11.2,0 V21 H20 a8,8 0 0 1 8,8 V39 a15,15 0 0 1 -15,15 H6 C-1,54 -6,51 -9.5,45.5 L-17.5,33 a4.9,4.9 0 0 1 7.8,-5.9 L-5.6,31.5 Z"
PLIS = "M5.6,21 V30 M13,22 V30 M20.4,22 V30"


def p(d, fond=None, trait=None, ep=0, t=None):
    """Un tracé ; [t] : (x, y, échelle, rotation)."""
    return dict(d=d, fond=fond, trait=trait, ep=ep, t=t)


def rond(x, y, r):
    return f"M{x - r},{y} a{r},{r} 0 1 1 {2 * r},0 a{r},{r} 0 1 1 {-2 * r},0 Z"


def carre(x, y, w, h, r):
    return f"M{x + r},{y} H{x + w - r} a{r},{r} 0 0 1 {r},{r} V{y + h - r} a{r},{r} 0 0 1 {-r},{r} H{x + r} a{r},{r} 0 0 1 {-r},{-r} V{y + r} a{r},{r} 0 0 1 {r},{-r} Z"


def main(x, y, e, angle=0, peau=CREME, bord=ENCRE, ep=3):
    t = (x, y, e, angle)
    return [p(MAIN, peau, bord, ep, t), p(PLIS, None, bord, ep * 0.75, t)]


def g(cx, cy, r, ep, couleur=CORAIL):
    """Le G : un anneau ouvert, et sa barre tournée vers le doigt."""
    k = 0.7071 * r
    return [p(f"M{cx + k:.2f},{cy - k:.2f} A{r},{r} 0 1 0 {cx + r},{cy} H{cx + r * 0.5:.2f}", None, couleur, ep)]


CLOCHE = "M0,-15 a2.6,2.6 0 0 1 2.6,2.6 V-11 C9,-9.6 12,-5 12,1 V8 L16,12.5 V14.5 H-16 V12.5 L-12,8 V1 C-12,-5 -9,-9.6 -2.6,-11 V-12.4 A2.6,2.6 0 0 1 0,-15 Z"

DESSINS = {
    "ic_emblem": (96, 96, [p(carre(2, 2, 92, 92, 28), ENCRE)] + g(47, 41, 25, 8.5) + main(45, 40, 0.84, 0, CREME, ENCRE, 4.6)),
    "ic_launcher_foreground": (108, 108, g(53.5, 48, 19.5, 6.8) + main(52, 47, 0.66, 0, CREME, ENCRE, 4.6)),
    "ic_launcher_monochrome": (108, 108, g(53.5, 48, 19.5, 6.8, BLANC) + [p(MAIN, None, BLANC, 4.6, (52, 47, 0.66, 0))]),
    "ic_launcher_background": (108, 108, [p("M0,0 H108 V108 H0 Z", ENCRE)]),
    # Un téléphone, trois étapes, et le doigt sur la bonne
    "ill_pas_a_pas": (104, 112, [
        p(rond(50, 58, 46), MENTHE),
        p(carre(24, 8, 50, 92, 11), BLANC, ENCRE, 3),
        p("M44,15.5 H54", None, ENCRE, 2.6),
        p(rond(35, 29, 4.2), SAPIN), p("M44,29 H63", None, MENTHE, 5),
        p(rond(35, 43, 4.2), SAPIN), p("M44,43 H58", None, MENTHE, 5),
        p(carre(31, 55, 36, 15, 7.5), PECHE, CORAIL, 3.4),
        p("M35,84 H52", None, MENTHE, 5),
    ] + main(58, 62, 0.86, -14, CREME, ENCRE, 3.4)),
    # La main, et la boucle qui recommence son geste
    "ill_tours_de_main": (104, 88, [
        p(rond(51, 45, 40), PECHE),
        p("M77.5,28.5 A31,31 0 1 0 82,45", None, CORAIL, 5),
        p("M79.5,15.5 V29.5 H65.5", None, CORAIL, 5),
        p(rond(49, 33, 8), BLANC, SAPIN, 3),
    ] + main(49, 33, 0.82, 0, CREME, ENCRE, 3.5)),
    # Une chute de dominos : la première pièce tombe, la cloche sonne
    "ill_reflexes": (104, 88, [
        p("M8,76 H98", None, ENCRE, 3),
        p(carre(-5.5, -40, 11, 40, 3.5), SAPIN, ENCRE, 3, (17, 74, 1, 38)),
        p(carre(-5.5, -40, 11, 40, 3.5), MENTHE, ENCRE, 3, (36, 74, 1, 24)),
        p(carre(-5.5, -40, 11, 40, 3.5), PECHE, ENCRE, 3, (53, 74, 1, 9)),
        p(CLOCHE, CORAIL, ENCRE, 3, (80, 55, 1, 0)),
        p("M-3.5,18 a3.5,3.5 0 0 0 7,0", ENCRE, None, 0, (80, 55, 1, 0)),
        p("M66,33 L61,27 M80,31 V23 M94,33 L99,27", None, CORAIL, 3.4),
    ]),
    "ic_hand": (24, 24, [p(MAIN, None, BLANC, 4.4, (9.3, 1.8, 0.385, 0))]),
}


def xml(w, h, formes):
    o = [f'<!-- Produit par brand/source/dessins.py -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="{w}dp" android:height="{h}dp" android:viewportWidth="{w}" android:viewportHeight="{h}">']
    for f in formes:
        a = f'android:pathData="{f["d"]}"'
        if f["fond"]:
            a += f' android:fillColor="{f["fond"]}"'
        if f["trait"]:
            a += f' android:strokeColor="{f["trait"]}" android:strokeWidth="{f["ep"]:g}" android:strokeLineCap="round" android:strokeLineJoin="round"'
        t = f["t"]
        if t:
            o.append(f'    <group android:translateX="{t[0]}" android:translateY="{t[1]}" android:scaleX="{t[2]}" android:scaleY="{t[2]}" android:rotation="{t[3]}">\n        <path {a} />\n    </group>')
        else:
            o.append(f"    <path {a} />")
    return "\n".join(o) + "\n</vector>\n"


def corps(formes):
    o = []
    for f in formes:
        a = f'd="{f["d"]}" fill="{f["fond"] or "none"}"'
        if f["trait"]:
            a += f' stroke="{f["trait"]}" stroke-width="{f["ep"]:g}" stroke-linecap="round" stroke-linejoin="round"'
        t = f["t"]
        if t:
            a += f' transform="translate({t[0]} {t[1]}) rotate({t[3]}) scale({t[2]})"'
        o.append(f"<path {a}/>")
    return "".join(o)


def svg(w, h, contenu, taille=None):
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{taille or w}" height="{(taille or w) * h // w}" viewBox="0 0 {w} {h}">{contenu}</svg>\n'


if __name__ == "__main__":
    for nom, (w, h, formes) in DESSINS.items():
        (RES / f"{nom}.xml").write_text(xml(w, h, formes))
    for nom in ("ic_emblem", "ill_pas_a_pas", "ill_tours_de_main", "ill_reflexes"):
        w, h, formes = DESSINS[nom]
        (BRAND / {"ic_emblem": "embleme.svg"}.get(nom, nom.replace("ill_", "").replace("_", "-") + ".svg")).write_text(svg(w, h, corps(formes), 480))
    # L'icône telle qu'un lanceur la montre : la partie centrale de 72 sur 108
    icone = corps(DESSINS["ic_launcher_background"][2] + DESSINS["ic_launcher_foreground"][2])
    (BRAND / "icone.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="18 18 72 72">{icone}</svg>\n')
