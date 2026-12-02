# HOW TO USE THESE FILES WITH GEMINI (read this yourself; do not paste it)

These files let a free Gemini chat act as your mentor for the whole project. They are small, separate pieces,
because free chats have limits (message size, number of messages, forgetting old messages).

## Files
| File | Paste into Gemini? | What it is |
|------|--------------------|-----------|
| 00-CORE-CONTEXT.md | YES, first message of EVERY new chat | rules, project, versions, ports, decisions, mistakes |
| STATE.md | YES, second message | what is done / not done (YOU update it) |
| 01-MASTER-PLAN.md | when planning or when behind | dates, checkpoints, cut rules |
| PHASE-n-....md | ONE per chat | file-by-file plan, commands, tests, errors for that phase |
| PROMPTS.md | no (copy prompts from it) | ready messages for review, hint, debug, explain, boilerplate |

## The best way (if you can)
Google AI Studio (aistudio.google.com) and the Gemini app can both be used for free. AI Studio normally accepts a much
longer context, so you can paste CORE + STATE + one PHASE + your code in one go. If the chat becomes slow or starts to
forget rules, start a NEW chat and paste CORE + STATE + the PHASE again. If your Gemini has "Gems" or custom
instructions, save 00-CORE-CONTEXT.md there once. (Check what your account offers; features change.)

## Session recipe (copy this order)
1. New chat. Paste 00-CORE-CONTEXT.md. Wait for Gemini's one-line reply ("Mode: MENTOR. Phase ...").
2. Paste STATE.md.
3. Paste the PHASE file you are working on.
4. Say what you want in ONE sentence + paste ONLY the 1-3 files involved (not the whole repo).
5. Do ONE small step. Run the verification command. Paste the output (first 30 lines of an error is enough).
6. End of day: update STATE.md (tick boxes, write the 3-line note), commit, push.

## How to keep Gemini honest (free models can be confidently wrong)
- Every answer must come with a verification command. If you did not run it, you do not know it works.
- If Gemini uses a class or property you never saw, ask: "Which Spring/Redis/Kafka doc page says this? Are you sure
  it exists in Spring Boot 3.5.6?" Then check the real docs (spring.io, redis.io, kafka.apache.org, testcontainers.com).
- If Gemini suggests javax.*, WebSecurityConfigurerAdapter, RestTemplate, spring.redis.*, or XML config: it is wrong for this project.
- If the answer is long, say: "Shorter. One step only."
- Compare against the decisions in CORE section F. Gemini may "improve" a decision. Ask why before accepting.
- You are the final reviewer. Run: mvn -B test, and read the log. Green tests + you can explain the code = done.

## Saving the free quota
- One task per message. Short messages. Paste only the relevant files.
- Do not paste logs longer than 40 lines; paste the first error and its "Caused by".
- Ask for hints first; the full code is longer (costs more and teaches less).
- New phase = new chat (fresh context).

## Your own safety rules
- Never paste .env or any key. Never paste passwords other than the local dev ones (agentgate/agentgate).
- Commit with your own name only; do not add an AI "Co-Authored-By" line.
- Run commands you do not understand? Ask Gemini to explain each part first. Never run a command that deletes data
  (docker compose down -v, FLUSHALL, git reset --hard, rm -rf) unless you know exactly what it removes.
- wedmatch containers/ports are NOT yours. Never stop them.

## The one-minute start for tomorrow
1. Docker Desktop on; `docker compose up -d`; `docker compose ps` (3 healthy).
2. New Gemini chat: paste CORE, STATE, PHASE-1. Say: "Mode: MENTOR. I want to do step 1 of Phase 1."
3. Write code; run the commands from the phase file; paste results.
