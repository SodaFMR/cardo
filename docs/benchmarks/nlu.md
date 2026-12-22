# NLU model benchmark

Written by `python -m cardo_nlu.evaluate --report` (see `ml/nlu/README.md`).

| | |
|---|---|
| Base model | `intfloat/multilingual-e5-small` @ `614241f622f53c4eeff9890bdc4f31cfecc418b3` |
| Licence | MIT |
| Encoder layers kept | 4 |
| Training data | 190950 train / 10050 dev examples |
| Best dev epoch | 6 (dev intent acc 99.18%) |
| Quantization | dynamic int8 (QInt8 weights, 7 bits per channel: MatMul + embedding Gather), onnxruntime quantize_dynamic |
| Model size | 15.63 MB (16,386,742 bytes) |
| Host latency (1 thread, 1,000 runs, median of 3 rounds) | p50 5.23 ms / p95 5.53 ms |

## Held-out accuracy

Acts = confidence ≥ 0.85, the app does it without asking; asks = between 0.5 and 0.85.

| Lang | n | Intent acc | Slot exact-match | Acts | Intent acc when it acts | Asks |
|---|---|---|---|---|---|---|
| EN | 4548 | 97.96% | 94.72% | 93.78% | 99.48% | 4.86% |
| ES | 4468 | 97.25% | 93.98% | 93.31% | 99.18% | 5.08% |
| EN, second set | 217 | 95.39% | 89.40% | 87.10% | 98.41% | 9.22% |
| ES, second set | 217 | 92.63% | 87.10% | 77.42% | 98.21% | 18.43% |

The errors of earlier models on the first set were read to find missing training sentences, so its figures are optimistic. Nobody has read which sentences of the second set fail. A third of that set is everyday talk that asks for nothing, chosen to be hard.

Targets: EN intent ≥ 95%: PASS, EN slot EM ≥ 90%: PASS, ES intent ≥ 95%: PASS, ES slot EM ≥ 90%: PASS, no confident mistake on risky commands: FAIL, size ≤ 40 MB: PASS, p95 ≤ 8 ms: PASS

## Questions: knowledge, web search or out of scope

| Lang | Gold | knowledge.query | web.search | out_of_scope | other |
|---|---|---|---|---|---|
| EN | knowledge.query | 142 | 0 | 0 | 7 |
| EN | web.search | 1 | 130 | 0 | 2 |
| EN | out_of_scope | 2 | 1 | 147 | 15 |
| ES | knowledge.query | 142 | 2 | 3 | 4 |
| ES | web.search | 3 | 126 | 0 | 1 |
| ES | out_of_scope | 0 | 1 | 147 | 16 |

## Confident mistakes on commands that call, write or delete (25)

The app runs 11 of them at once. For the other 14 it reads the command back and waits for a yes, or only opens a draft.

| Lang | Text | Gold | Predicted (conf) | Problem | Runs at once |
|---|---|---|---|---|---|
| EN | return the shoes i bought | out_of_scope — | reminder.cancel (0.91) task='shoes' | wrong command | yes |
| ES | oye quiero que me recuerdes esta tarde recoger la receta de la farmacia | reminder.create datetime='esta tarde'; task='recoger la receta de la farmacia' | reminder.cancel (0.92) datetime='esta tarde'; task='recoger la receta de la farmacia' | wrong command | yes |
| EN | like cancel my reminder about the meeting on thursday | reminder.cancel datetime='on thursday' | reminder.cancel (0.98) task='the meeting'; datetime='on thursday' | wrong target | yes |
| EN | okay the pasta's ready stop the timer | timer.control — | timer.control (0.97) label="pasta's" | wrong target | yes |
| EN | switch off every alarm for the weekend | alarm.control datetime='the weekend' | alarm.control (0.98) datetime='every'; datetime='the weekend' | wrong target | yes |
| ES | cancela las dos alarmas | alarm.control — | alarm.control (0.98) label='dos' | wrong target | yes |
| ES | deja de contar el tiempo del bizcocho cancela ese temporizador | timer.control label='bizcocho' | timer.control (0.98) label='tiempo del'; label='bizcocho' | wrong target | yes |
| ES | elimina los dos temporizadores | timer.control — | timer.control (0.93) duration='dos' | wrong target | yes |
| ES | la alarma de la medicina ya no la necesito bórrala | alarm.control label='medicina' | alarm.control (1.00) label='la'; label='medicina' | wrong target | yes |
| ES | mañana no madrugo quita la alarma | alarm.control — | alarm.control (0.99) datetime='mañana' | wrong target | yes |
| ES | pues cancela mi recordatorio de la reunión del jueves | reminder.cancel datetime='jueves' | reminder.cancel (0.98) task='la reunión'; datetime='jueves' | wrong target | yes |
| EN | respond to just cardo | cardo.settings — | message.reply (0.92) message_body='just cardo' | wrong command | no |
| ES | contéstale que es mi madre | call.control — | message.reply (0.98) message_body='es mi madre' | wrong command | no |
| EN | drop the status meeting from my calendar | calendar.control event_title='status' | calendar.control (0.97) — | wrong target | no |
| EN | get rid of the parents evening event | calendar.control event_title='parents evening' | calendar.control (0.98) event_title='parents'; datetime='evening' | wrong target | no |
| EN | message priya call me asap | message.send contact='priya'; message_body='call me asap' | message.send (0.98) contact='priya'; message_body='call me'; contact='asap' | wrong target | no |
| EN | text luis that the flight was delayed by two hours so i will land around nine thirty tonight please tell mom not to wait up | message.send contact='luis'; message_body='the flight was delayed by two hours so i will land around nine thirty tonight please tell mom not to wait up' | message.send (0.99) contact='luis'; message_body='the flight was delayed by two hours so i will land around nine thirty tonight please'; contact='mom'; message_body='not to wait up' | wrong target | no |
| EN | text my brother and say happy anniversary to you and maria we love you both | message.send contact='brother'; message_body='happy anniversary to you and maria we love you both' | message.send (0.99) contact='brother'; message_body='happy anniversary'; message_body='you and'; contact='maria'; message_body='we love you both' | wrong target | no |
| EN | text my brother dan that i'm running about forty minutes late because the train is stuck outside reading so tell mum not to wait for dinner and to save me a plate and i'll heat it up when i get in | message.send contact='brother dan'; message_body="i'm running about forty minutes late because the train is stuck outside reading so tell mum not to wait for dinner and to save me a plate and i'll heat it up when i get in" | message.send (0.98) contact='brother dan'; message_body="i'm running about forty minutes late because the train is stuck outside reading"; contact='mum'; message_body="not to wait for dinner and to save me a plate and i'll heat it up when i get in" | wrong target | no |
| ES | dile a papá que llame a la abuela | message.send contact='papá'; message_body='llame a la abuela' | message.send (0.99) contact='papá'; message_body='llame'; message_body='la'; contact='abuela' | wrong target | no |
| ES | el fontanero no viene borra la cita | calendar.control event_title='fontanero' | calendar.control (0.93) event_title='fontanero'; datetime='viene' | wrong target | no |
| ES | envía un correo a chen diciendo te envío los archivos mañana a primera hora para que los revises antes de la reunión con el cliente | email.compose contact='chen'; message_body='te envío los archivos mañana a primera hora para que los revises antes de la reunión con el cliente' | email.compose (0.98) contact='chen'; message_body='te envío los archivos mañana a primera hora para'; message_body='los revises antes de la reunión'; email_subject='con'; contact='el'; email_subject='cliente' | wrong target | no |
| ES | manda un mensaje a miguel que dice oye tío estuve viendo el piso ayer y la verdad es que está muy bien pero el dueño pide dos meses de fianza más el primero así que avísame si todavía quieres venir a verlo conmigo el viernes | message.send contact='miguel'; message_body='oye tío estuve viendo el piso ayer y la verdad es que está muy bien pero el dueño pide dos meses de fianza más el primero así que avísame si todavía quieres venir a verlo conmigo el viernes' | message.send (0.99) contact='miguel'; contact='oye'; message_body='tío estuve viendo el piso ayer y la verdad es que está muy bien pero el dueño pide dos meses de fianza más el primero así que avísame' | wrong target | no |
| ES | oye mándale un wasap a hugo vienes al partido | message.send contact='hugo'; message_body='vienes al partido' | message.send (0.98) messaging_app='wasap'; contact='hugo vienes'; message_body='partido' | wrong target | no |
| ES | redacta un correo para la profesora núñez con asunto prórroga del trabajo de fin de grado y en el cuerpo diciendo que llevo dos semanas con un problema familiar y te agradecería mucho unos días más para entregarlo | email.compose contact='profesora núñez'; email_subject='prórroga del trabajo de fin de grado'; message_body='llevo dos semanas con un problema familiar y te agradecería mucho unos días más para entregarlo' | email.compose (0.98) contact='la'; contact='profesora núñez'; email_subject='prórroga del trabajo de fin de grado y en el cuerpo'; message_body='llevo dos semanas con un problema familiar y te agradecería mucho unos días más para'; email_subject='entregarlo' | wrong target | no |

In the second set there are 3, and the app runs 2 at once.

## Weakest intents

| Lang | Intent | n | Intent acc | Slot exact-match |
|---|---|---|---|---|
| ES | knowledge.query | 151 | 94.04% | 80.13% |
| EN | message.send | 75 | 100.00% | 74.67% |
| ES | weather.query | 69 | 91.30% | 84.06% |
| ES | calendar.create | 67 | 98.51% | 79.10% |
| ES | calendar.query | 76 | 96.05% | 81.58% |
| ES | message.send | 73 | 100.00% | 78.08% |
| ES | reminder.list | 72 | 98.61% | 80.56% |
| EN | out_of_scope | 165 | 89.09% | 90.30% |
| EN | knowledge.query | 149 | 95.30% | 84.56% |
| ES | contact.query | 60 | 91.67% | 88.33% |
| EN | reminder.create | 86 | 100.00% | 81.40% |
| ES | reminder.create | 88 | 98.86% | 82.95% |

## Ten most-confused intent pairs

| Gold | Predicted | Count |
|---|---|---|
| cardo.no | out_of_scope | 7 |
| cardo.repeat | out_of_scope | 6 |
| media.now | knowledge.query | 5 |
| chitchat.identity | out_of_scope | 4 |
| chitchat.thanks | cardo.yes | 4 |
| timer.show | out_of_scope | 4 |
| web.search | knowledge.query | 4 |
| call.history | out_of_scope | 3 |
| chitchat.greeting | out_of_scope | 3 |
| knowledge.query | out_of_scope | 3 |

## 30 worst examples

| Lang | Text | Gold intent | Predicted (conf) | Gold slots | Predicted slots |
|---|---|---|---|---|---|
| ES | contéstale que es mi madre | call.control | message.reply (0.98) ✗ | — | message_body='es mi madre' ✗ |
| EN | open notes app | note.show | app.open (0.98) ✗ | — | app_name='notes' ✗ |
| ES | busca cómo se dice gracias en alemán | web.search | translate.text (0.97) ✗ | search_query='cómo se dice gracias en alemán' | search_query='gracias'; language='alemán' ✗ |
| ES | a qué temperatura hierve el agua | knowledge.query | web.search (0.97) ✗ | search_query='agua' | search_query='a qué temperatura hierve el agua' ✗ |
| ES | dame nueve minutos más | alarm.control | timer.control (0.97) ✗ | — | duration='nueve minutos' ✗ |
| ES | pon la alarma de las 7:30 mejor a las 8 | alarm.control | alarm.set (0.96) ✗ | datetime='las 7:30'; new_datetime='a las 8' | datetime='las 7:30'; datetime='a las 8' ✗ |
| EN | how many days are in a year | knowledge.query | convert.units (0.95) ✗ | search_query='year' | unit_to='days'; quantity='a'; unit_from='year' ✗ |
| EN | alarm for tomorrow set | alarm.next | alarm.set (0.95) ✗ | — | datetime='tomorrow' ✗ |
| ES | cuántos días tiene un año | knowledge.query | convert.units (0.95) ✗ | search_query='año' | unit_to='días'; quantity='un'; unit_from='año' ✗ |
| ES | hazme una lista de reproducción para correr | out_of_scope | media.play (0.93) ✗ | — | media_query='lista de reproducción para correr' ✗ |
| ES | prende la lámpara del cel | device.flashlight | out_of_scope (0.92) ✗ | on_off='prende' | — ✗ |
| EN | google how to say thank you in japanese | web.search | translate.text (0.92) ✗ | search_query='how to say thank you in japanese' | search_query='thank you'; language='japanese' ✗ |
| EN | respond to just cardo | cardo.settings | message.reply (0.92) ✗ | — | message_body='just cardo' ✗ |
| ES | busca quién ganó las elecciones | web.search | knowledge.query (0.92) ✗ | search_query='quién ganó las elecciones' | search_query='elecciones' ✗ |
| EN | return the shoes i bought | out_of_scope | reminder.cancel (0.91) ✗ | — | task='shoes' ✗ |
| ES | pues a cuánto queda la estación | maps.directions | timer.show (0.91) ✗ | destination='estación' | label='estación' ✗ |
| EN | i've already paid the rent | reminder.cancel | out_of_scope (0.90) ✗ | task='paid the rent' | — ✗ |
| EN | what did i have for lunch yesterday | out_of_scope | calendar.query (0.90) ✗ | — | event_title='lunch' ✗ |
| EN | how much is a tesla | web.search | knowledge.query (0.90) ✗ | search_query='how much is a tesla' | search_query='how much'; search_query='tesla' ✗ |
| EN | when was the first phone call made | knowledge.query | call.history (0.89) ✗ | search_query='first phone call' | — ✗ |
| ES | a cuánto está el oro | web.search | knowledge.query (0.89) ✗ | search_query='a cuánto está el oro' | search_query='oro' ✗ |
| ES | añade recoger a los niños del cole el viernes a las 3 15 | calendar.create | reminder.create (0.88) ✗ | event_title='recoger a los niños del cole'; datetime='el viernes a las 3 15' | task='recoger a los niños del cole'; datetime='el viernes a las 3 15' ✗ |
| EN | is pineapple on pizza good | out_of_scope | web.search (0.87) ✗ | — | search_query='is pineapple on pizza good' ✗ |
| ES | recuérdame cuál es el número de pablo | contact.query | reminder.create (0.86) ✗ | contact='pablo' | task='es el número de pablo' ✗ |
| ES | tengo algún correo guardado de esteban | contact.query | message.read (0.86) ✗ | contact='esteban' | messaging_app='correo'; contact='esteban' ✗ |
| ES | cómo nacen los bebés | knowledge.query | web.search (0.85) ✗ | search_query='bebés' | search_query='cómo nacen los bebés' ✗ |
| ES | bueno cuál es el sentido de la vida | knowledge.query | out_of_scope (0.84) ✗ | search_query='vida' | — ✗ |
| ES | cuál fue el primer teléfono móvil | knowledge.query | out_of_scope (0.83) ✗ | search_query='primer teléfono móvil' | — ✗ |
| ES | tengo que llevar paraguas | weather.query | maps.directions (0.80) ✗ | — | destination='paraguas' ✗ |
| ES | llamada de la selva | out_of_scope | call.history (0.77) ✗ | — | contact='selva' ✗ |
