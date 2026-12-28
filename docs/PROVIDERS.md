# Choosing a model in SkyGlide

Start with **Built-in commands**. Open an app, arrange a window, calculate a percentage or try a supported draft without supplying an API key. Windows can also use a model you run yourself. In Android's model picker you can check on-device Gemini Nano availability or save your own Google AI Studio key. See [Gemini for Windows and Android](GEMINI-TASKS.md) for the separate voice and screen paths.

## Windows text providers

Choose **Settings → Manage models**. For a local server, load a model that fits the PC, enter the identifier the server reports and check the connection. Choose **Use … for this session** in the bar. A local address identifies the immediate destination only. Check whether the server itself forwards prompts before sending private information.

The optional provider receives the user request, including a transcript when speech is used, with SkyGlide’s routing instructions. The text route omits desktop captures, control labels and conversation history. A response can suggest an action for review. Account and external sessions use separate permissions. [Privacy and storage](../PRIVACY.md)

These are examples from vendor documentation reviewed on 26 December 2026. Availability, request options and pricing vary by account and server. Use a currently enabled model. A successful catalog lookup alone cannot confirm streaming or billing behavior.

| Provider | Request route | Model selection |
| --- | --- | --- |
| [Ollama](https://docs.ollama.com/api/chat) | `127.0.0.1:11434/api/chat` | Use an installed local tag. The docs show `gemma4`. |
| [LM Studio](https://lmstudio.ai/docs/developer/openai-compat) | `127.0.0.1:1234/v1/chat/completions` | Use the loaded model ID from the server. |
| [OpenAI](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create) | `api.openai.com/v1/chat/completions` | The reference includes `gpt-6-luna`. Check JSON output and streaming support. |
| [Anthropic](https://platform.claude.com/docs/en/api/openai-sdk) | `api.anthropic.com/v1/chat/completions` | The compatibility guide shows `claude-opus-5-6`. Anthropic describes this adapter as an evaluation path. Treat it as experimental. |
| [Google Gemini](https://ai.google.dev/gemini-api/docs/openai) | `generativelanguage.googleapis.com/v1beta/openai/chat/completions` | The compatible API guide uses `gemini-helium`. |
| [DeepSeek](https://api-docs.deepseek.com/) | `api.deepseek.com/chat/completions` | Check for `deepseek-flash` in the current catalog. |
| [OpenRouter](https://openrouter.ai/docs/api/reference/overview) | `openrouter.ai/api/v1/chat/completions` | Use a provider-qualified name such as `openai/gpt-5.2`. Check the downstream provider too. |
| Custom server | A trusted HTTPS base path or `http://127.0.0.1:PORT/v1` | Provide the base URL without a trailing slash. The server needs the models catalog and streamed Chat Completions. |

For a hosted text connection, enter the highest applicable input and output rates, in USD per million tokens, and a positive daily limit. Otherwise the meter blocks text requests. Check both the estimated reservation and usage on the provider dashboard. An incomplete usage record holds the reservation until the next UTC day. Set account-side limits too. Additional processing costs and price changes can make actual charges differ.

## Live voice

[OpenAI Realtime](https://developers.openai.com/api/docs/models/gpt-realtime-2.1) uses `gpt-realtime-2.1`. [Gemini Live](https://ai.google.dev/gemini-api/docs/live) uses `gemini-live-1`. These sessions use temporary credentials, separate consent and separate billing. Read the [microphone instructions](../README.md#voice-and-troubleshooting) before starting. End the session to stop streaming.

## Verification scope

Endpoint selection, key isolation, estimated reservations, interrupted responses, text-only routing and simulated voice transports have automated checks. No paid API calls or live microphone sessions were used to validate these examples. Before relying on a provider, try a non-private prompt, check the destination and meter, then end the session. Use built-in commands if the model or its required options are unavailable.
