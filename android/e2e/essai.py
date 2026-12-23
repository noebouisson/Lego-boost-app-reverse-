#!/usr/bin/env python3
"""Essaie l'app comme un utilisateur : touche, glisse, tape du texte, et prend des captures.

Usage : essai.py <nom> <complet|court>. Un appareil ou émulateur doit être branché (adb), avec l'app installée.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "fr.blockwork"
name, mode = sys.argv[1:3]


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=90).stdout


def shell(command):
    return adb("shell", command)


def nodes():
    """Éléments à l'écran : (texte, gauche, haut, droite, bas)."""
    for _ in range(6):
        shell("rm -f /sdcard/vue.xml; uiautomator dump /sdcard/vue.xml")
        try:
            tree = ET.fromstring(adb("exec-out", "cat", "/sdcard/vue.xml"))
            break
        except ET.ParseError:
            time.sleep(1)
    else:
        raise SystemExit("écran illisible")
    found = []
    for node in tree.iter("node"):
        box = [int(n) for n in re.findall(r"-?\d+", node.get("bounds"))]
        for text in {node.get("text"), node.get("content-desc")} - {"", None}:
            found.append((text, *box))
    return found


def find(pattern, wait=20, last=False):
    """Premier élément dont le texte correspond, en attendant qu'il apparaisse."""
    limit = time.time() + wait
    seen = []
    while True:
        seen = nodes()
        matches = [n for n in seen if re.search(pattern, n[0])]
        if matches:
            return matches[-1 if last else 0]
        if time.time() > limit:
            shot("echec")
            print("journal", shell("logcat -d -s AndroidRuntime:E ActivityTaskManager:I ActivityManager:I | tail -40"))
            raise SystemExit(f"« {pattern} » absent. À l'écran : {[n[0] for n in seen]}")


def tap(pattern, **options):
    print("touche", pattern, flush=True)
    _, left, top, right, bottom = find(pattern, **options)
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
    time.sleep(0.8)


def drag(start, end):
    """Monte d'abord, puis va au but, comme un doigt qui sort un bloc de la palette."""
    (x0, y0), (x1, y1) = start, end
    points = [(x0, y0 + (y1 - y0) * i // 6) for i in range(1, 7)] + [(x0 + (x1 - x0) * i // 6, y1) for i in range(1, 7)]
    moves = "; ".join(f"input motionevent MOVE {x} {y}" for x, y in points)
    shell(f"input motionevent DOWN {x0} {y0}; {moves}; input motionevent UP {x1} {y1}")
    time.sleep(1)


def shot(label):
    time.sleep(0.6)
    data = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    with open(f"captures/{name}-{label}.png", "wb") as file:
        file.write(data)
    print(time.strftime("%H:%M:%S"), "capture", label, flush=True)


def scroll_to(pattern):
    """Fait défiler une fenêtre vers le bas jusqu'à un élément."""
    for _ in range(8):
        matches = [n for n in nodes() if re.search(pattern, n[0])]
        if matches:
            return matches[0]
        shell(f"input swipe {width // 2} {int(height * 0.75)} {width // 2} {int(height * 0.4)} 400")
        time.sleep(1)
    return find(pattern)


def template(label):
    """Bloc de la palette, après l'avoir fait défiler si besoin."""
    for _ in range(6):
        blocks = [n for n in nodes() if n[0].startswith("Bloc ")]
        for block in blocks:
            if block[0] == "Bloc " + label and block[1] + 60 * dp < width:
                return block[1] + int(20 * dp), middle(block)[1]
        y = middle(blocks[0])[1]
        shell(f"input swipe {int(width * 0.8)} {y} {int(width * 0.3)} {y} 400")
        time.sleep(1)
    check(False, f"le bloc « {label} » est dans la palette")


def middle(node):
    return (node[1] + node[3]) // 2, (node[2] + node[4]) // 2


def after(node, distance):
    """Point à droite d'un élément, à cette distance en dp."""
    return node[3] + int(distance * dp), middle(node)[1]


def check(condition, message):
    if not condition:
        shot("echec")
        raise SystemExit(message)
    print("vérifié :", message, flush=True)


def connect():
    tap("^Connecter$")
    tap("^Simulation$")
    tap("^Connecter$", last=True)
    find("^Hub simulé$")


def type_code(text):
    for line in text.split("\n"):
        if line:
            shell("input text " + "'" + line.replace(" ", "%s") + "'")
        shell("input keyevent 66")


def python_project():
    """Projet Python : saisie au clavier, décalage automatique, exécution."""
    tap("^Python$")
    tap("^Nouveau projet$")
    find("^Résultat$")
    tap("^Code Python$")
    type_code('for i in range(3):\nprint(i * 2)')
    time.sleep(1)
    shot("clavier")
    code = " ".join(n[0] for n in nodes())
    check("for i in range(3):\n    print(i * 2)" in code, "le retour à la ligne décale le code")
    if "Lancer" not in code:
        shell("input keyevent 4")
        time.sleep(1)
    tap("^Lancer$")
    find("0\n2\n4")
    shot("python")
    tap("^Retour$")


size = re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1]
width, height = max(int(s) for s in size), min(int(s) for s in size)
density = int(re.findall(r"\d+", shell("wm density"))[-1])
is_phone = min(int(s) for s in size) * 160 // density < 560
dp = density / 160 * (0.8 if is_phone else 1)

shell(f"am force-stop {APP}; pm clear {APP}; logcat -c; settings put secure show_ime_with_hard_keyboard 1")
shell(f"am start -W -n {APP}/{APP}.ui.MainActivity")
# L'émulateur est en anglais : au premier lancement, l'app aussi.
find("^New project$", wait=60)
tap("^Français$")
find("^Nouveau projet$")
shot("accueil")

if mode == "complet":
    # Hub réel : l'autorisation est demandée, et l'app reste en vie sans robot.
    tap("^Connecter$")
    tap("^Connecter$", last=True)
    tap("^(Allow|Autoriser)$")
    find("Recherche du hub|Bluetooth")
    shot("hub-reel")
    tap("^Fermer$")
    if any(n[0].startswith("Recherche") for n in nodes()):
        tap("^Recherche")
        tap("^Déconnecter$")
        tap("^Fermer$")

connect()
shot("simulateur")
tap("^Fermer$")
tap("^Aventures$")
find("^Niveau 1, ")
shot("carte")

if mode == "complet":
    # Niveau 1 : sortir « rouler » de la palette et le coller au déclencheur.
    tap("^Niveau 1, ")
    tap("^Actions$")
    drag(template("Rouler pendant"), after(find("^au démarrage$"), 50))
    shot("niveau")
    find("1 bloc · ")
    tap("^Lancer$")
    find("^Mission réussie !$")
    time.sleep(1.5)
    shot("victoire")
    tap("^Suivant$")
    find("^2. Feu vert$")
    tap("^Retour$")
    find("^3 / 60$")

    # Projet libre : boucle, bloc déposé dans la boucle vide, nombre changé, corbeille.
    tap("^Mes projets$")
    tap("^Nouveau projet$")
    tap("^Contrôle$")
    drag(template("Répéter"), after(find("^au démarrage$"), 50))
    tap("^Actions$")
    drag(template("Couleur de la lumière"), after(find("^fois$"), 60))
    tap("^3$")
    shot("pave")
    tap("^4$")
    tap("^OK$")
    shot("blocs")
    tap("^Lancer$")
    time.sleep(2)
    tap("^Hub simulé$")
    log = scroll_to("LED : couleur")[0]
    check(log.count("LED : couleur n° 6") == 4, "la lumière est bien dans la boucle, répétée 4 fois")
    tap("^Fermer$")
    drag(middle(find("^lumière$")), middle(find("^Corbeille$")))
    tap("^Retour$")
    find("^1 script · 2 blocs$")
    shot("projets")

def python_level():
    """Niveau Python 1, gagné avec un bouton de raccourci."""
    tap("^Aventures$")
    tap("^Niveau 1, Bonjour robot$")
    find("^Résultat$")
    tap("^avance$")
    if not any(n[0] == "Lancer" for n in nodes()):
        shell("input keyevent 4")
        time.sleep(1)
    shot("niveau-python")
    tap("^Lancer$")
    find("^Mission réussie !$")
    tap("^Carte$")
    find("^3 / 60$")
    shot("carte-python")


def english():
    """Tout en anglais : le programme écrit en français marche encore, et un niveau se gagne en anglais."""
    tap("^English$")
    find("^Adventures$")
    find("^Simulated hub$")
    tap("^Level 1, Hello robot$")
    find("^Output$")
    check("robot.avance(1)" in " ".join(n[0] for n in nodes()), "le code français est gardé")
    tap("^Run$")
    find("^Mission complete!$")
    shot("victoire-anglais")
    tap("^Next$")
    find("^2. Green light$")
    tap("^Python code$")
    type_code('robot.forward(2)\nrobot.light("green")')
    if not any(n[0] == "Run" for n in nodes()):
        shell("input keyevent 4")
        time.sleep(1)
    shot("python-anglais")
    tap("^Run$")
    find("^Mission complete!$")
    tap("^Map$")
    find("^6 / 60$")
    tap("^Blocks$")
    tap("^Level 1, Let's go!$")
    tap("^Actions$")
    shot("blocs-anglais")
    tap("^Back$")
    tap("^My projects$")
    find("^New project$")
    shot("accueil-anglais")
    # La langue choisie reste au lancement suivant.
    tap("^Français$")
    find("^Nouveau projet$")
    shell(f"am force-stop {APP}; am start -W -n {APP}/{APP}.ui.MainActivity")
    find("^Nouveau projet$", wait=60)


tap("^Mes projets$")
python_project()
python_level()
english()
check(shell(f"pidof {APP}").strip() != "", "l'app est toujours en vie")
check("FATAL EXCEPTION" not in shell("logcat -d -s AndroidRuntime:E"), "aucun plantage")
