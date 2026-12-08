# Maya AI – Hindi Voice Assistant

Maya AI is a personal Hindi voice and text assistant designed to run locally on an Android phone using Termux and a local AI language model.

## Features
- Hindi text and voice interaction
- Speech input using Termux API
- Hindi voice responses using text-to-speech
- Local AI model support through llama.cpp server
- Personal memory stored locally in `memory.json`
- Basic learning and conversation memory

## Requirements
- Android phone
- Termux
- Python
- Termux:API
- llama.cpp server
- A compatible GGUF model

## Project Setup
Keep the project folder at `~/MayaAI/`.

Place the AI model at `~/MayaAI/models/maya.gguf`.

## Run Maya AI
Start the local AI server:

```bash
llama-server -m ~/MayaAI/models/maya.gguf --host 127.0.0.1 --port 45829 -c 2048
```

Open another Termux session and run:

```bash
python ~/MayaAI/maya.py
```

## Privacy
- Personal memory is stored locally in `memory.json`.
- The AI model and personal memory are not included in this public repository.
- Do not upload passwords, API tokens or private personal information.

## Project Status
Maya AI is an ongoing personal project. Development and improvements are in progress.

## Author
Pramod
