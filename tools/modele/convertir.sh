#!/usr/bin/env bash
# Convertit le Gemma entraîné pour l'appli : convertir.sh dossier_fusionne dossier_sortie
# Recette « blocs de 32 » : la documentation de litert-torch 0.12.0 prévient que l'ancienne (dynamic_wi4_afp32)
# peut fortement dégrader un petit modèle. Contexte de 8192 comme dans l'appli (MailAi).
set -euo pipefail
FUSION=$1; SORTIE=$2
# uv et pas « python3 -m venv » : le Python de Kaggle n'a pas de quoi mettre pip dans un nouvel environnement.
if [ ! -x /kaggle/tmp/venv-conversion/bin/python ]; then
  uv venv -q --python 3.12 /kaggle/tmp/venv-conversion
  uv pip install -q --python /kaggle/tmp/venv-conversion/bin/python "litert-torch==0.12.0" "tf-nightly==2.23.0.dev20261203"
fi
# use_v2 et delete_in_memory_params : lit les poids au fur et à mesure. Sans eux, les 30 Go de mémoire de Kaggle ne suffisent pas.
# use_v2 a besoin de tf-nightly, que litert-torch n'installe pas.
CUDA_VISIBLE_DEVICES="" /kaggle/tmp/venv-conversion/bin/python -m litert_torch.generative.export_hf \
  --model="$FUSION" --output_dir="$SORTIE" --task=text_generation --target=cpu_gpu \
  --quantization_recipe=gemma4_mixed48_b32_octav --llm_metadata_max_num_tokens_override=8192 --bundle_litert_lm=True \
  --use_v2=True --delete_in_memory_params=True
ls -lh "$SORTIE"
