#!/usr/bin/env bash
# Convertit le Gemma entraîné pour l'appli : convertir.sh dossier_fusionne dossier_sortie
# Recette « blocs de 32 » : la documentation de litert-torch 0.12.0 prévient que l'ancienne (dynamic_wi4_afp32)
# peut fortement dégrader un petit modèle. Contexte de 8192 comme dans l'appli (MailAi).
set -euo pipefail
FUSION=$1; SORTIE=$2
python3 -m venv /kaggle/tmp/venv-conversion
/kaggle/tmp/venv-conversion/bin/pip install -q "litert-torch==0.12.0"
CUDA_VISIBLE_DEVICES="" /kaggle/tmp/venv-conversion/bin/python -m litert_torch.generative.export_hf \
  --model="$FUSION" --output_dir="$SORTIE" --task=text_generation --target=cpu_gpu \
  --quantization_recipe=gemma4_mixed48_b32_octav --llm_metadata_max_num_tokens_override=8192 --bundle_litert_lm=True
ls -lh "$SORTIE"
