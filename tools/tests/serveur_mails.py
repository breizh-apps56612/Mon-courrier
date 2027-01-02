#!/usr/bin/env python3
"""Remplit le serveur de mails de test (GreenMail, lancé par le workflow) comme une vraie boîte :
les mails français du compte démo, plus des factures avec de vrais PDF de différentes tailles.

Les gros PDF (plus de 32 Ko) ne sont pas téléchargés tout de suite par l'appli : c'est le cas
des vraies boîtes, où l'ouverture des pièces jointes a déjà échoué sur téléphone.

Option --gros N : ajoute une grosse boîte synthétique de N mails (fils de discussion, HTML, images dans le texte,
pièces jointes de tous types, noms de fichiers accentués ou très longs, PDF annoncé sans type, gros fichiers,
dates étalées sur deux ans). Tout est inventé : aucune vraie donnée.

Usage : python3 tools/tests/serveur_mails.py [hôte] [port SMTP] [destinataire] [--gros N]
"""
import base64
import io
import struct
import zipfile
import email
import glob
import os
import random
import re
import smtplib
import sys
import time
import zlib
from datetime import datetime, timedelta
from email.message import EmailMessage
from email.utils import formatdate

GROS = 0
if "--gros" in sys.argv:
    i = sys.argv.index("--gros")
    GROS = int(sys.argv[i + 1])
    del sys.argv[i:i + 2]
# --sans fr-29,fr-30 : mails démo à ne pas envoyer (le stress test de l'IA a ses propres bulletins de paie, dont les
# bonnes réponses ne tiennent que si la boîte n'en a pas d'autres).
SANS = []
if "--sans" in sys.argv:
    i = sys.argv.index("--sans")
    SANS = sys.argv[i + 1].split(",")
    del sys.argv[i:i + 2]
HOTE = sys.argv[1] if len(sys.argv) > 1 else "127.0.0.1"
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 3025
A = sys.argv[3] if len(sys.argv) > 3 else "testeur@banc.test"
RACINE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")


MOIS = ("janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre")


def dates_du_jour(octets):
    """« {{JOUR+1}} » et « {{RECU-3}} » deviennent de vraies dates, comme dans DemoDataLoader.kt."""
    if b"{{" not in octets:
        return octets

    def date(m):
        jour = datetime.now() + timedelta(days=int(m[2]), minutes=-2 if m[1] == "RECU" else 0)
        return formatdate(jour.timestamp(), localtime=True) if m[1] == "RECU" else f"{jour.day} {MOIS[jour.month - 1]} {jour.year}"
    return re.sub(r"\{\{(JOUR|RECU)([+-]\d+)\}\}", date, octets.decode("utf-8")).encode("utf-8")


def pdf(titre, taille):
    """Vrai PDF lisible (une page avec un titre), complété par un flux d'image pour atteindre la taille voulue."""
    texte = f"BT /F1 24 Tf 72 720 Td ({titre}) Tj ET".encode()
    bourrage = zlib.compress(random.Random(titre).randbytes(max(0, taille - 1200)), 0)
    objets = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R "
        b"/Resources << /Font << /F1 5 0 R >> /XObject << /Im1 6 0 R >> >> >>",
        b"<< /Length %d >>\nstream\n" % len(texte) + texte + b"\nendstream",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        b"<< /Type /XObject /Subtype /Image /Width 1 /Height 1 /ColorSpace /DeviceGray /BitsPerComponent 8 "
        b"/Filter /FlateDecode /Length %d >>\nstream\n" % len(bourrage) + bourrage + b"\nendstream",
    ]
    sortie = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    positions = []
    for i, o in enumerate(objets, 1):
        positions.append(len(sortie))
        sortie += b"%d 0 obj\n" % i + o + b"\nendobj\n"
    xref = len(sortie)
    sortie += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objets) + 1)
    sortie += b"".join(b"%010d 00000 n \n" % p for p in positions)
    sortie += b"trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objets) + 1, xref)
    return bytes(sortie)


# Tailles variées : petit PDF téléchargé d'office, gros PDF téléchargés seulement à l'ouverture.
FACTURES = [
    ("Garage Exemple <contact@garage.example>", "Votre devis", "devis_reparation.pdf", 491_000),
    ("Mairie Exemple <accueil@mairie.example>", "Votre attestation", "Attestation_.3f2a9c10-77b1.pdf", 2_200_000),
    ("Assurance Exemple <service@assurance.example>", "Votre contrat", "CONTRAT D'ASSURANCE 2 ANS.pdf", 62_000),
    ("Opérateur Exemple <facture@operateur.example>", "Votre facture de décembre", "facture_decembre.pdf", 25_000),
]


def png(graine, cote=64):
    """Vraie image PNG (dégradé) de cote x cote pixels."""
    def bloc(nom, data):
        return struct.pack(">I", len(data)) + nom + data + struct.pack(">I", zlib.crc32(nom + data) & 0xffffffff)
    lignes = b"".join(b"\0" + bytes((x * 4 + y + graine) % 256 for x in range(cote) for _ in range(3)) for y in range(cote))
    return (b"\x89PNG\r\n\x1a\n" + bloc(b"IHDR", struct.pack(">IIBBBBB", cote, cote, 8, 2, 0, 0, 0))
            + bloc(b"IDAT", zlib.compress(lignes)) + bloc(b"IEND", b""))


# Plus petite image JPEG valide (1 x 1 pixel).
JPEG = base64.b64decode(
    "/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////"
    "////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA=")


def bureautique(nom, texte):
    """Document Office minimal (zip) : .docx ou .xlsx."""
    tampon = io.BytesIO()
    with zipfile.ZipFile(tampon, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml", '<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>')
        z.writestr("word/document.xml" if nom.endswith(".docx") else "xl/workbook.xml", f"<doc>{texte}</doc>")
    return tampon.getvalue()


def archive(texte):
    tampon = io.BytesIO()
    with zipfile.ZipFile(tampon, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("lisez-moi.txt", texte)
        z.writestr("photos/photo.png", png(7))
    return tampon.getvalue()


EXPEDITEURS = [
    "Camille Exemple <camille@famille.example>", "Club de Hand Exemple <bureau@club.example>",
    "Banque Exemple <alertes@banque.example>", "Boutique Exemple <commandes@boutique.example>",
    "Lycée Exemple <vie-scolaire@lycee.example>", "Mutuelle Exemple <remboursements@mutuelle.example>",
    "Voisin Exemple <voisin@quartier.example>", "Impôts Exemple <ne-pas-repondre@impots.example>",
    "Transporteur Exemple <suivi@colis.example>", "Agence Exemple <locations@agence.example>",
    "Énergie Exemple <factures@energie.example>", "Covoiturage Exemple <trajets@covoit.example>",
    "Soldes Exemple <promo@soldes.example>", "Réseau Social Exemple <notifications@reseau.example>",
]
THEMES = [
    ("Compte rendu de la réunion du {n}", "Voici le compte rendu, avec les décisions prises sur le gymnase."),
    ("Relevé de compte n° {n}", "Votre relevé mensuel est disponible en pièce jointe."),
    ("Commande {n} expédiée", "Votre commande quitte notre entrepôt aujourd'hui, livraison sous trois jours."),
    ("Bulletin trimestriel {n}", "Les appréciations des professeurs et le calendrier des conseils de classe."),
    ("Remboursement de soins {n}", "Un remboursement de lunettes a été versé sur votre compte."),
    ("Photos du barbecue {n}", "Les photos de samedi, la tarte aux mirabelles a eu beaucoup de succès."),
    ("Avis d'imposition {n}", "Votre avis est disponible dans votre espace particulier."),
    ("Quittance de loyer {n}", "Veuillez trouver la quittance de loyer de ce mois."),
    ("Échéancier électricité {n}", "Nouvel échéancier de mensualisation pour votre contrat."),
    ("Vente privée : -40 % jusqu'à dimanche ({n})", "Profitez de nos remises exceptionnelles, désinscription en bas."),
    ("Vous avez {n} nouvelles notifications", "Trois personnes ont aimé votre publication."),
    ("Trajet Rennes Nantes {n}", "Votre réservation de covoiturage est confirmée, départ place de la gare."),
]
# Pièces jointes de tous types : (nom, type MIME annoncé, fabrique). Le PDF « octet-stream » imite les serveurs
# qui n'annoncent pas le type : l'appli doit quand même le donner comme PDF.
PIECES = [
    ("releve_{n}.pdf", "application/pdf", lambda n: pdf(f"Releve {n}", 40_000 + n * 997 % 300_000)),
    ("Compte rendu réunion n°{n} (version finale).pdf", "application/pdf", lambda n: pdf(f"CR {n}", 120_000)),
    ("scan_{n}.pdf", "application/octet-stream", lambda n: pdf(f"Scan {n}", 90_000)),
    ("photo_{n}.png", "image/png", lambda n: png(n, 96)),
    ("IMG_{n}.jpg", "image/jpeg", lambda n: JPEG),
    ("bulletin_{n}.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
     lambda n: bureautique("a.docx", f"Bulletin {n}")),
    ("budget_{n}.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
     lambda n: bureautique("a.xlsx", f"Budget {n}")),
    ("photos_{n}.zip", "application/zip", lambda n: archive(f"Archive {n}")),
    ("invitation_{n}.ics", "text/calendar", lambda n: b"BEGIN:VCALENDAR\r\nVERSION:2.0\r\nEND:VCALENDAR\r\n"),
    ("liste_{n}.csv", "text/csv", lambda n: "nom;quantité\npommes;3\n".encode()),
    ("un nom de fichier vraiment très long pour voir si l'écran le coupe proprement sans rien casser {n}.pdf",
     "application/pdf", lambda n: pdf(f"Long {n}", 30_000)),
]


def grosse_boite(smtp, nombre):
    alea = random.Random(2026)
    maintenant = time.time()
    fils = {}
    for n in range(1, nombre + 1):
        de = alea.choice(EXPEDITEURS)
        sujet, texte = alea.choice(THEMES)
        sujet = sujet.format(n=n)
        msg = EmailMessage()
        msg["From"], msg["To"] = de, A
        msg["Date"] = formatdate(maintenant - alea.randint(0, 730) * 86400 - alea.randint(0, 86400), localtime=True)
        msg["Message-ID"] = f"<synthetique-{n}@banc.test>"
        if fils and alea.random() < 0.15:  # réponse dans un fil existant
            parent, sujet_parent = alea.choice(list(fils.items()))
            msg["In-Reply-To"] = msg["References"] = parent
            sujet = "Re: " + sujet_parent
        else:
            fils[msg["Message-ID"]] = sujet
        msg["Subject"] = sujet
        corps = f"Bonjour,\n\n{texte}\n\nRéférence {n}.\n\nBonne journée"
        msg.set_content(corps)
        if alea.random() < 0.3:  # version HTML, parfois avec une image dans le texte
            image = alea.random() < 0.4
            html = f"<p>Bonjour,</p><p><b>{texte}</b></p>" + ('<p><img src="cid:image1"></p>' if image else "")
            msg.add_alternative(html, subtype="html")
            if image:
                msg.get_payload()[1].add_related(png(n), maintype="image", subtype="png", cid="<image1>")
        for _ in range(alea.choice([0, 0, 1, 1, 1, 2, 3])):
            nom, mime, fabrique = alea.choice(PIECES)
            principal, secondaire = mime.split("/")
            msg.add_attachment(fabrique(n), maintype=principal, subtype=secondaire, filename=nom.format(n=n))
        smtp.send_message(msg)
    # Cas limites, une fois chacun : très gros PDF, mail avec dix pièces jointes, mail transféré en pièce jointe.
    gros = EmailMessage()
    gros["From"], gros["To"], gros["Subject"] = EXPEDITEURS[1], A, "Plans du gymnase en haute définition"
    gros.set_content("Le plan complet est joint (gros fichier).")
    gros.add_attachment(pdf("Plans", 9_000_000), maintype="application", subtype="pdf", filename="plans_gymnase_HD.pdf")
    smtp.send_message(gros)
    dix = EmailMessage()
    dix["From"], dix["To"], dix["Subject"] = EXPEDITEURS[0], A, "Toutes les photos des vacances"
    dix.set_content("Dix photos d'un coup.")
    for i in range(10):
        dix.add_attachment(png(i, 128), maintype="image", subtype="png", filename=f"vacances_{i + 1}.png")
    smtp.send_message(dix)
    transfere = EmailMessage()
    transfere["From"], transfere["To"], transfere["Subject"] = EXPEDITEURS[6], A, "Tr: message de la copropriété"
    transfere.set_content("Je te transfère le message ci-joint.")
    interne = EmailMessage()
    interne["From"], interne["Subject"] = "Syndic Exemple <syndic@copro.example>", "Assemblée générale"
    interne.set_content("Convocation à l'assemblée générale.")
    interne.add_attachment(pdf("Convocation", 50_000), maintype="application", subtype="pdf", filename="convocation_AG.pdf")
    transfere.add_attachment(interne)
    smtp.send_message(transfere)
    return nombre + 3


def infolettres(smtp):
    """Une liste jamais lue, avec le désabonnement officiel par mail : l'appli doit la proposer d'elle-même."""
    for n in range(1, 5):
        msg = EmailMessage()
        msg["From"], msg["To"], msg["Subject"] = "Infolettre Exemple <infos@lettre.example>", A, f"La lettre du jardin n° {n}"
        msg["Date"] = formatdate(time.time() - (4 + n * 7) * 86400, localtime=True)
        msg["Message-ID"] = f"<infolettre-{n}@banc.test>"
        msg["List-Unsubscribe"] = "<mailto:desabonnement@banc.test?subject=stop-jardin>, <https://lettre.example/stop>"
        msg.set_content("Bonjour,\n\nCe mois-ci, on taille les rosiers.\n\nBonne lecture")
        smtp.send_message(msg)
    return 4


def main():
    envoyes = 0
    with smtplib.SMTP(HOTE, PORT, timeout=30) as smtp:
        # La grosse boîte d'abord : l'appli ne télécharge que les mails les plus récents (numéros les plus hauts
        # sur le serveur) ; les mails démo et les factures, que les scénarios cherchent, doivent arriver en dernier.
        if GROS:
            envoyes += grosse_boite(smtp, GROS)
            envoyes += infolettres(smtp)
        for chemin in sorted(glob.glob(os.path.join(RACINE, "backend/demo/src/main/resources/mailbox/inbox/fr-*.eml"))):
            if any(os.path.basename(chemin).startswith(n + "-") for n in SANS):
                continue
            msg = email.message_from_bytes(dates_du_jour(open(chemin, "rb").read()))
            del msg["To"]
            msg["To"] = A
            smtp.sendmail(msg.get("From", "demo@example.com"), [A], msg.as_bytes())
            envoyes += 1
        for i, (de, sujet, fichier, taille) in enumerate(FACTURES):
            msg = EmailMessage()
            msg["From"], msg["To"], msg["Subject"] = de, A, sujet
            msg["Date"] = formatdate(localtime=True)
            msg.set_content(f"Bonjour,\n\nVous trouverez ci-joint le document « {fichier} ».\n\nCordialement")
            msg.add_attachment(pdf(sujet, taille), maintype="application", subtype="pdf", filename=fichier)
            smtp.send_message(msg)
            envoyes += 1
    print(f"{envoyes} mails déposés dans la boîte de {A}")


if __name__ == "__main__":
    main()
