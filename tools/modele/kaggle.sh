#!/usr/bin/env bash
# Lance le carnet d'entraînement sur Kaggle (carnet privé, GPU T4 x2), ou attend sa fin : kaggle.sh lancer | etat | attendre
# Demande KAGGLE_API_TOKEN. Le modèle entraîné (2,5 Go) reste sur Kaggle : seuls la note et le journal sont lus.
set -euo pipefail
ICI=$(cd "$(dirname "$0")" && pwd)
NOM=mon-courrier-entrainer-gemma
UTILISATEUR=$(kaggle config view | sed -n 's/^- username: *//p')
[ -n "$UTILISATEUR" ] && [ "$UTILISATEUR" != None ] || { echo "Kaggle ne reconnaît pas le jeton"; exit 1; }
echo "::add-mask::$UTILISATEUR"  # le journal de GitHub est public
CARNET="$UTILISATEUR/$NOM"

case "$1" in
lancer)
  D=$(mktemp -d)
  cp "$ICI/entrainement-kaggle.ipynb" "$D/"
  cat > "$D/kernel-metadata.json" <<J
{"id": "$CARNET", "title": "Mon Courrier entrainer Gemma", "code_file": "entrainement-kaggle.ipynb", "language": "python",
 "kernel_type": "notebook", "is_private": true, "enable_gpu": true, "enable_internet": true, "machine_shape": "NvidiaTeslaT4",
 "dataset_sources": [], "competition_sources": [], "kernel_sources": [], "model_sources": []}
J
  kaggle kernels push -p "$D" | tee "$D/reponse.txt"
  # La commande peut finir sans erreur alors que Kaggle a refusé le carnet.
  ! grep -qiE "error|denied|not verified" "$D/reponse.txt"
  ;;
etat)
  # Ce que le carnet en cours a déjà écrit : Kaggle le renvoie depuis le début, puis en direct, d'où la coupure.
  kaggle kernels status "$CARNET" || true
  L=$(mktemp)
  timeout 75 kaggle kernels logs "$CARNET" --follow > "$L" 2>&1 || true
  echo "$(date -u +%H:%M) UTC, $(wc -l < "$L") lignes. Les dernières utiles :"
  tr '\r' '\n' < "$L" | grep -vE 'it/s|s/it|examples/s|^[[:space:]]*$|LiteRT-Torch|^Convert|START|_pytree|^Decomp' | awk '!vu[$0]++' | cut -c1-600 | tail -260 || true
  ;;
attendre)
  ETAT=inconnu
  for _ in $(seq 1 110); do  # 5 h 30 au plus
    sleep 180
    ETAT=$(kaggle kernels status "$CARNET" 2>&1 || true)
    echo "$(date -u +%H:%M) $ETAT" >&2
    if grep -qiE "complete|error|cancel" <<< "$ETAT"; then break; fi
  done
  S=$(mktemp -d)
  kaggle kernels output "$CARNET" -p "$S" --file-pattern '.*\.(md|json|log)$' >&2 || true
  if [ -f "$S/bilan.md" ]; then cat "$S/bilan.md"; exit 0; fi
  echo "Pas de note. Dernier état : $ETAT"
  python3 - "$S" <<'P'
import glob, json, sys
for f in glob.glob(sys.argv[1] + "/*.log"):
    brut = open(f, encoding="utf-8").read()
    try:
        brut = "".join(x.get("data", "") for x in json.loads(brut))
    except ValueError:
        pass
    print("\n".join(brut.splitlines()[-150:]))
P
  exit 1
  ;;
esac
