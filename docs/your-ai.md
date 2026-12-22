# Your AI

Cardo answers by itself whatever it can. In the mode "Your AI", a request it cannot answer goes to an AI account that belongs to the user. This page says how the connection works, which official pages it follows and what has not been tried yet.

It is only in Cardo. Cardo Offline has none of this code.

## Who pays

Only the user pays, with their own account. Cardo has no server, no shared key, no developer account and no client secret, and the build fails if a file of the repository or an APK holds anything with the shape of a key.

| Connection | How it connects | Who charges |
| --- | --- | --- |
| ChatGPT | "Continue with ChatGPT", in the browser | It counts towards the limits of the user's ChatGPT plan |
| OpenRouter | Sign-in in the browser | OpenRouter, from the credit bought there. Cardo suggests a limit of 5 dollars for the key |
| OpenAI | A key that the user pastes | OpenAI, from the user's API account. A ChatGPT plan does not include it |
| Claude | A key that the user pastes | Anthropic, from the user's Console account. A Claude plan does not include it |

One account is connected at a time. The screen says who charges before the user connects it.

## Which requests go to the AI

- Commands stay on the phone, also in the middle of a conversation with the AI.
- "What is a fjord", "the capital of France", the weather and exchange rates are answered as in "Online answers". If Wikipedia does not know, the question goes to the AI.
- Other questions, such as "why do cats purr" or "what can I cook with eggs", go to the AI. Without an account Cardo would open them in the browser.
- Several things to do in one sentence, such as "remind me to buy wine and set an alarm for seven", go to the AI, which puts them on one card. Cardo by itself does one thing at a time. With the phone locked or in the car they stay with Cardo. A message or a note that is being dictated does not count as several things.
- "Search the web for cheap flights" opens the browser, because it asks for a search.
- When Cardo is not sure of having understood a question, it asks "Shall I ask your AI?" and sends nothing until the user says yes.
- Once the AI has answered, the next questions of that conversation go to it too, until the panel closes.

## What is sent

- The words of the request, as text. The audio stays on the phone.
- The conversation that is open, up to ten questions. Closing the panel deletes it.
- Cardo's own instructions, the language, the local date and time, and the list of what Cardo can propose.
- A picture of the screen, only after the user asks for it, sees it and taps "Send it". Android gives the picture only when both "Use text from screen" and "Use screenshot" are on in the assistant settings of the phone, and it gives Cardo the texts of the app together with it. Cardo does not read those texts. When the panel opens without a question about the screen, Cardo tells Android to give it neither.
- For a creation, its source code when the user asks for a change.

Contacts, messages, notes, calendar and reminders are not sent. When the AI proposes a message, it uses the name that the user said, and the phone looks up the number.

The panel shows "Sent to" and the name of the provider before the first byte leaves, and keeps it there while that answer is open. It goes away when nothing could be sent, for example at the limit of the day or without a connection. Cardo's own commands (alarms, calls, settings) are understood on the phone and are not sent.

## What the AI can do

It can answer, and it can propose from a closed list: notes, reminders, alarms, timers, calendar events, a draft of a message or an email, directions, and a creation or a document. Cardo checks each proposal again, shows it on a card and waits for a tap. A spoken "yes" is not enough. Each accepted step runs through the same checks as a spoken command, including the ones of the lock screen.

After a picture of the screen or a web search, the AI can only propose notes, reminders, alarms and timers until the conversation closes, because what it read may have been written by somebody else.

With the phone locked, or in the car, it only answers.

## Stopping it

A tap on the flower ends the answer. While it is being said, Cardo also listens for "stop", "be quiet", "shut up" or "enough" ("para", "cállate", "basta" or "silencio" in Spanish). The microphone hears Cardo's own voice too, so a word that is part of the sentence being said does not count. How well this works depends on the speaker and the microphone of each phone, and it has only been tested with text.

## A dot of the user

For a user who has a dot at OpenAI and writes down its address in the account screen:

- "Tell my dot to book a table for two" opens the mail app with an email to that address, ready to send. Email is the channel that OpenAI documents. Cardo does not send it.
- "What did my dot say?" reads aloud the notifications of the ChatGPT app, if Cardo has notification access. They are not sent to any AI.

OpenAI documents no public way for an app to talk to a dot, so there is nothing more than this. Reading those notifications has been tested with made-up ones, not with the ones that the ChatGPT app really shows.

## Limits in Cardo

- 100 requests a day, which the user can change.
- One request for each thing the user asks. It is not repeated by itself once the answer has begun.
- 4,000 tokens for an answer, which include what the model spends on thinking. The text stops at 6,000 characters.
- A creation can take up to three corrections, and each one is another request.

## Where the account is kept

Tokens and keys are in a file that is encrypted with a key of the Android Keystore, one for each provider. The file is not part of any backup. Cardo writes no token, key, question or answer in its log. "Disconnect" deletes the file and the key. With ChatGPT it also asks OpenAI to end the session, and says so when OpenAI does not confirm it.

## The sign-in with ChatGPT

Cardo uses the flow that OpenAI describes for open-source apps:

1. Cardo opens `auth.openai.com` in the browser with the client `dynamic_agent_client`, PKCE (`S256`), a state and a nonce, and the scope `chatgpt.tokens.use.direct`.
2. The user signs in, names this copy of Cardo and allows it to use the plan. OpenAI registers it for that user.
3. The browser returns to `http://127.0.0.1` with a port that Cardo listens on while the sign-in lasts.
4. Cardo exchanges the code, checks the signature and the contents of the ID token, and checks that the plan's scope was granted.
5. Requests go to `api.openai.com/v1/responses` with the user's token. The token is renewed when it is about to end.

Cardo does not use the sign-in, the client or the stored tokens of any other app.

## Official pages

Read on 22 December 2026.

| Subject | Page |
| --- | --- |
| Sign-in for open-source apps | https://developers.openai.com/siwc/token-sharing-open-source, with its pages on sign-in, models, errors, sessions, tokens and the limits of the preview |
| Sign-in on a phone | https://developers.openai.com/siwc/native-mobile |
| Names and labels on the screen | https://developers.openai.com/siwc/ui-ux-guidelines |
| OpenAI: streaming, functions, pictures, web search, errors | https://developers.openai.com/api/docs/guides/streaming-responses, `/function-calling`, `/images-vision`, `/tools-web-search`, `/error-codes` |
| OpenAI: models and prices | https://developers.openai.com/api/docs/models, https://developers.openai.com/api/docs/pricing |
| Claude: messages and streaming | https://platform.claude.com/docs/en/api/messages, https://platform.claude.com/docs/en/build-with-claude/streaming |
| Claude: errors and limits | https://platform.claude.com/docs/en/api/errors, https://platform.claude.com/docs/en/api/rate-limits |
| Claude: why an answer stops, effort, web search | https://platform.claude.com/docs/en/build-with-claude/handling-stop-reasons, https://platform.claude.com/docs/en/build-with-claude/effort, https://platform.claude.com/docs/en/agents-and-tools/tool-use/web-search-tool |
| Claude: models and prices | https://platform.claude.com/docs/en/about-claude/models/overview, https://platform.claude.com/docs/en/about-claude/pricing |
| OpenRouter: sign-in | https://openrouter.ai/docs/guides/overview/auth/oauth |
| OpenRouter: answers, tools, web search, errors, limits | https://openrouter.ai/docs/api/reference/responses/overview, `/basic-usage`, `/tool-calling`, `/web-search`, https://openrouter.ai/docs/api/reference/errors-and-debugging, https://openrouter.ai/docs/api/reference/limits |

The prices in the app are the ones of those pages on that day. They are only used for the estimate on the account screen, and the screen says that it is one.

## Tried, and not verified

Tried on 22 December 2026 against OpenAI's servers, without an account:

- OpenAI accepts the request of an app without a developer account and shows its sign-in page, with `127.0.0.1` and any port.
- It refuses an invented client, a return address that is not on `127.0.0.1`, an invented code and an invented token, with the errors that the pages describe.

Tried on the same day on an emulator with Android 17 and Chrome 145:

- "Continue with ChatGPT" opens OpenAI's own page over Cardo, and the page says "To continue to Cardo".
- With a pretend OpenAI in its place, allowing the access brings the user back to Cardo by itself, and Cardo exchanges the code, checks who answered and shows the models of the account. Android asked for no permission.
- With pretend servers for OpenAI and Claude: an expired token is renewed and the question answered, a session that ended says so and can be connected again, and disconnecting ends the session at the server and deletes everything on the phone. A key that is refused says so.
- Answers appear while they are being written, with "Sent to" and the provider above them. A tap on the bloom stops the answer, and Cardo closes the connection.
- A sentence with several things to do becomes one card. The steps that stay switched on are done, the ones switched off are not, and "Undo" takes them back. A tool that the server made up was ignored.
- "What is on my screen" shows the picture without the panel in it, and nothing leaves until "Send it". With "No", or with the settings of the phone switched off, nothing leaves.
- A creation goes on with the panel closed and the screen off, and a notification says that it is ready. This was tried with a stand-in for the library of creations.

Not verified, because it needs a real account:

- The page where the user allows Cardo to use the plan, and the return to Cardo from browsers other than Chrome.
- The exchange and the renewal of the tokens, and the end of the session.
- Which plans OpenAI lets in. Its page names Plus and Pro.
- The models of the plan, web search with the plan, and the errors at its limits.
- The sign-in with OpenRouter, and answers from OpenAI, OpenRouter and Claude with a real key.

The tests run all of it against a server on the same computer that answers as the pages say.
