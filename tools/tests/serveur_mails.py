#!/usr/bin/env python3
"""Remplit le serveur de mails de test (GreenMail, lancé par le workflow) comme une vraie boîte :
les mails français du compte démo, plus des factures avec de vrais PDF de différentes tailles.

Les gros PDF (plus de 32 Ko) ne sont pas téléchargés tout de suite par l'appli : c'est le cas
des vraies boîtes, où l'ouverture des pièces jointes a déjà échoué sur téléphone.

Usage : python3 tools/tests/serveur_mails.py [hôte] [port SMTP] [destinataire]
"""
import email
import glob
import os
import random
import smtplib
import sys
import zlib
from email.message import EmailMessage
from email.utils import formatdate

HOTE = sys.argv[1] if len(sys.argv) > 1 else "127.0.0.1"
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 3025
A = sys.argv[3] if len(sys.argv) > 3 else "testeur@banc.test"
RACINE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")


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


def main():
    envoyes = 0
    with smtplib.SMTP(HOTE, PORT, timeout=30) as smtp:
        for chemin in sorted(glob.glob(os.path.join(RACINE, "backend/demo/src/main/resources/mailbox/inbox/fr-*.eml"))):
            msg = email.message_from_bytes(open(chemin, "rb").read())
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
