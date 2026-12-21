#!/usr/bin/env python3
"""Histogramme d'un vidage mémoire Java (HPROF standard, après hprof-conv) : nombre d'objets et octets par classe.

Ne lit que les noms de classes et les tailles, jamais le contenu des objets : le résultat ne contient aucune donnée
de l'utilisateur. Sert à trouver ce qui remplit la mémoire quand une appli manque de mémoire (OutOfMemoryError).

Usage : python3 tools/banc/histogramme_hprof.py <fichier.hprof> [nombre de lignes]
"""
import struct
import sys
from collections import defaultdict

TAILLES = {4: 1, 5: 2, 6: 4, 7: 8, 8: 1, 9: 2, 10: 4, 11: 8}
NOMS_PRIMITIFS = {4: "boolean[]", 5: "char[]", 6: "float[]", 7: "double[]", 8: "byte[]", 9: "short[]", 10: "int[]", 11: "long[]"}


def histogramme(chemin):
    donnees = open(chemin, "rb").read()
    fin_entete = donnees.index(b"\0") + 1
    ident = struct.unpack(">I", donnees[fin_entete:fin_entete + 4])[0]
    fmt_id = ">I" if ident == 4 else ">Q"
    pos = fin_entete + 12
    chaines, noms_classes, champs_taille = {}, {}, {}
    nombre, octets = defaultdict(int), defaultdict(int)

    def lire_id(p):
        return struct.unpack(fmt_id, donnees[p:p + ident])[0]

    def taille_type(t):
        return ident if t == 2 else TAILLES[t]

    while pos < len(donnees):
        tag = donnees[pos]
        longueur = struct.unpack(">I", donnees[pos + 5:pos + 9])[0]
        corps, pos = pos + 9, pos + 9 + longueur
        if tag == 0x01:
            chaines[lire_id(corps)] = donnees[corps + ident:corps + longueur].decode("utf-8", "replace")
        elif tag == 0x02:
            noms_classes[lire_id(corps + 4)] = lire_id(corps + 8 + ident)
        elif tag in (0x0C, 0x1C):
            p, fin = corps, corps + longueur
            while p < fin:
                sous = donnees[p]
                p += 1
                if sous == 0xFF or sous == 0x05 or sous == 0x07:
                    p += ident
                elif sous == 0x01:
                    p += 2 * ident
                elif sous in (0x02, 0x03, 0x08):
                    p += ident + 8
                elif sous in (0x04, 0x06):
                    p += ident + 4
                elif sous == 0x20:
                    classe = lire_id(p)
                    p += ident + 4 + 6 * ident
                    champs_taille[classe] = struct.unpack(">I", donnees[p:p + 4])[0]
                    p += 4
                    n = struct.unpack(">H", donnees[p:p + 2])[0]
                    p += 2
                    for _ in range(n):
                        t = donnees[p + 2]
                        p += 3 + taille_type(t)
                    n = struct.unpack(">H", donnees[p:p + 2])[0]
                    p += 2
                    for _ in range(n):
                        t = donnees[p + ident]
                        p += ident + 1 + taille_type(t)
                    n = struct.unpack(">H", donnees[p:p + 2])[0]
                    p += 2 + n * (ident + 1)
                elif sous == 0x21:
                    classe = lire_id(p + ident + 4)
                    taille = struct.unpack(">I", donnees[p + 2 * ident + 4:p + 2 * ident + 8])[0]
                    nombre[("c", classe)] += 1
                    octets[("c", classe)] += taille + 2 * ident
                    p += 2 * ident + 8 + taille
                elif sous == 0x22:
                    n = struct.unpack(">I", donnees[p + ident + 4:p + ident + 8])[0]
                    classe = lire_id(p + ident + 8)
                    nombre[("a", classe)] += 1
                    octets[("a", classe)] += n * ident + 16
                    p += 2 * ident + 8 + n * ident
                elif sous == 0x23:
                    n = struct.unpack(">I", donnees[p + ident + 4:p + ident + 8])[0]
                    t = donnees[p + ident + 8]
                    nombre[("p", t)] += 1
                    octets[("p", t)] += n * TAILLES[t] + 16
                    p += ident + 9 + n * TAILLES[t]
                else:  # sous-enregistrement Android non converti : on arrête ce segment
                    break

    def nom(cle):
        genre, valeur = cle
        if genre == "p":
            return NOMS_PRIMITIFS.get(valeur, "?[]")
        base = chaines.get(noms_classes.get(valeur), f"classe@{valeur:x}").replace("/", ".")
        return base + ("[] (objets)" if genre == "a" else "")

    return sorted(((octets[c], nombre[c], nom(c)) for c in octets), reverse=True)


if __name__ == "__main__":
    lignes = int(sys.argv[2]) if len(sys.argv) > 2 else 40
    resultat = histogramme(sys.argv[1])
    total = sum(o for o, _, _ in resultat)
    print(f"Total : {total // 1024} Ko dans {sum(n for _, n, _ in resultat)} objets\n")
    print(f"{'Ko':>10} {'objets':>10}  classe")
    for o, n, c in resultat[:lignes]:
        print(f"{o // 1024:>10} {n:>10}  {c}")
