#!/usr/bin/env python3
"""Entraîne Gemma 4 E2B (LoRA) sur les exemples inventés, puis fusionne : python3 entrainer.py exemples.jsonl dossier_fusionne

Prévu pour une carte graphique T4 de Kaggle (16 Go).
"""
import json
import sys

from unsloth import FastModel  # à importer avant transformers et trl
from unsloth.chat_templates import get_chat_template, train_on_responses_only
from datasets import Dataset
from trl import SFTConfig, SFTTrainer

exemples, sortie = sys.argv[1], sys.argv[2]
LONGUEUR = 6144

modele, jetons = FastModel.from_pretrained("unsloth/gemma-4-E2B-it", max_seq_length=LONGUEUR, load_in_4bit=True, full_finetuning=False)
modele = FastModel.get_peft_model(
    modele, r=16, lora_alpha=16, lora_dropout=0, bias="none", random_state=3407,
    finetune_vision_layers=False, finetune_language_layers=True, finetune_attention_modules=True, finetune_mlp_modules=True,
)
jetons = get_chat_template(jetons, chat_template="gemma-4")
compter = getattr(jetons, "tokenizer", jetons)

textes, trop_longs = [], 0
for ligne in open(exemples, encoding="utf-8"):
    messages = json.loads(ligne)["messages"]
    t = jetons.apply_chat_template(messages, tokenize=False, add_generation_prompt=False).removeprefix("<bos>")
    if len(compter(t, add_special_tokens=False)["input_ids"]) > LONGUEUR:
        trop_longs += 1  # coupé, il apprendrait des réponses sans fin
        continue
    textes.append(dict(text=t))
print(f"{len(textes)} exemples gardés, {trop_longs} trop longs")
print("Début d'un exemple :", textes[0]["text"][:300], "\nFin :", textes[0]["text"][-600:])

essai = Dataset.from_list(textes[-40:])
appris = Dataset.from_list(textes[:-40])
entraineur = SFTTrainer(
    model=modele, tokenizer=jetons, train_dataset=appris, eval_dataset=essai,
    args=SFTConfig(
        dataset_text_field="text", max_seq_length=LONGUEUR, per_device_train_batch_size=1, per_device_eval_batch_size=1,
        gradient_accumulation_steps=4, num_train_epochs=1, learning_rate=1e-4, warmup_steps=10, lr_scheduler_type="linear",
        optim="adamw_8bit", weight_decay=0.001, seed=3407, logging_steps=5, eval_strategy="steps", eval_steps=50,
        save_strategy="no", report_to="none", output_dir="/kaggle/tmp/suivi",
    ),
)
# Seules les réponses de l'IA comptent, pas les consignes ni les mails.
entraineur = train_on_responses_only(entraineur, instruction_part="<|turn>user\n", response_part="<|turn>model\n")
vus = [x for x in entraineur.train_dataset[0]["labels"] if x != -100]
assert vus, "Aucune réponse à apprendre : le gabarit de discussion ne correspond pas"
print("Ce qui est appris dans le premier exemple :", compter.decode(vus)[:600])
print(entraineur.train().metrics)
modele.save_pretrained("/kaggle/working/lora")  # petit : permet de reprendre la suite sans tout réentraîner
modele.save_pretrained_merged(sortie, jetons, save_method="merged_16bit")
