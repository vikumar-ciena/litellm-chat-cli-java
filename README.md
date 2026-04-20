# LiteLLM Chat CLI (Java)

A command-line AI chat agent written in Java that uses **LiteLLM** as the LLM gateway.  
LiteLLM's proxy exposes an OpenAI-compatible REST API, allowing the agent to talk to OpenAI, Anthropic, Gemini, Ollama, and many other providers through a single endpoint.

## Architecture

```
┌───────────────────────────────┐
│   CLI (Main.java)             │  ← JLine-powered terminal with history
│   ChatSession.java            │  ← Maintains multi-turn conversation
│   LiteLLMClient.java          │  ← HTTP calls to LiteLLM proxy
└──────────────┬────────────────┘
               │ HTTP POST /chat/completions
               ▼
      ┌─────────────────┐
      │  LiteLLM Proxy  │  (localhost:4000)
      └──────┬──────────┘
             │ routes to chosen model
             ▼
     OpenAI / Anthropic / Ollama / …
```

## Prerequisites

| Tool    | Version |
|---------|---------|
| Java    | 17+     |
| Maven   | 3.8+    |
| Python  | 3.9+    |
| LiteLLM | latest  |

## 1. Start the LiteLLM proxy

### Install LiteLLM

```bash
pip install 'litellm[proxy]'
```

### Option A – OpenAI backend

```bash
export OPENAI_API_KEY=sk-...

litellm --model gpt-4o --port 4000
```

### Option B – Anthropic Claude

```bash
export ANTHROPIC_API_KEY=sk-ant-...

litellm --model claude-3-5-sonnet-20241022 --port 4000
```

### Option C – Local Ollama (no API key needed)

```bash
# Start Ollama first: https://ollama.com
ollama pull llama3.2

litellm --model ollama/llama3.2 --port 4000
```

### Option D – config.yaml for multiple models

```yaml
# litellm_config.yaml
model_list:
  - model_name: gpt-4o
    litellm_params:
      model: gpt-4o
      api_key: os.environ/OPENAI_API_KEY

  - model_name: claude-sonnet
    litellm_params:
      model: claude-3-5-sonnet-20241022
      api_key: os.environ/ANTHROPIC_API_KEY
```

```bash
litellm --config litellm_config.yaml --port 4000
```

## 2. Build the agent

```bash
cd litellm-chat-cli-java
mvn clean package -q
```

This produces `target/litellm-chat-cli-java-1.0.0.jar`.

## Running against a local Ollama LLM (no proxy needed)

You can bypass the LiteLLM proxy entirely and talk directly to a local Ollama server.

### 1. Install Ollama (macOS)

```bash
brew install ollama
```

### 2. Start the Ollama server

```bash
ollama serve
```

Ollama listens on `http://localhost:11434` by default.

### 3. Pull a model (in a separate terminal)

```bash
ollama pull llama3.2
```

### 4. Verify the model is available

```bash
ollama list
```

### 5. Run the agent against local Ollama

```bash
java -jar target/litellm-chat-cli-java-1.0.0.jar \
  --url http://localhost:11434 \
  --model ollama/llama3.2

# Or with the OLLAMA_HOST env var
java -jar target/litellm-chat-cli-java-1.0.0.jar \
  --url http://$OLLAMA_HOST \
  --model ollama/llama3.2
```

> **Note:** The Java agent sends requests to `{url}/v1/chat/completions` which Ollama
> exposes at `/v1/chat/completions` (added in Ollama 0.1.24+). No API key is required —
> `--key` can be omitted or set to any non-empty string.

## 3. Run the agent

### Default (uses gpt-3.5-turbo, proxy at localhost:4000)

```bash
java -jar target/litellm-chat-cli-java-1.0.0.jar
```

### Custom model / proxy via environment variables

```bash
export LITELLM_BASE_URL=http://localhost:4000
export LITELLM_API_KEY=sk-placeholder   # or your real key if proxy requires one
export LITELLM_MODEL=claude-sonnet      # model name registered in LiteLLM

java -jar target/litellm-chat-cli-java-1.0.0.jar
```

### Custom system prompt (pass as arguments)

```bash
java -jar target/litellm-chat-cli-java-1.0.0.jar "You are a senior Linux security analyst. Answer in bullet points."
```

## Environment variables

| Variable          | Default                  | Description                              |
|-------------------|--------------------------|------------------------------------------|
| `LITELLM_BASE_URL` | `http://localhost:4000` | URL of the LiteLLM proxy server          |
| `LITELLM_API_KEY`  | `sk-placeholder`        | API key forwarded in Authorization header|
| `LITELLM_MODEL`    | `gpt-3.5-turbo`         | Model name as configured in LiteLLM      |

## CLI commands

| Command    | Description                        |
|------------|------------------------------------|
| `/clear`   | Clear conversation history         |
| `/history` | Show current turn count            |
| `/model`   | Print model and proxy info         |
| `/help`    | Show all commands                  |
| `/exit`    | Quit the agent                     |

Arrow keys cycle through input history (provided by JLine).

## Project structure

```
litellm-chat-cli-java/
├── pom.xml
└── src/
    └── main/
        └── java/
            └── com/
                └── agent/
                    ├── Main.java            # CLI entry point & REPL loop
                    ├── LiteLLMClient.java   # HTTP client for LiteLLM proxy
                    └── ChatSession.java     # Conversation history manager
```
