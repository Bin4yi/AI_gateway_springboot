# PROMPTS.md - ready-to-copy messages for Gemini (do not paste this whole file; copy ONE prompt)

Always start a new chat with: 00-CORE-CONTEXT.md, then STATE.md, then ONE PHASE file. Then use these.

## 1. Start of a session
"Mode: MENTOR. Phase <n>. Today I want to do: <one line>. Tell me the next ONE step and the command to verify it. Do not write the solution."

## 2. Learn a concept (cheap and safe)
"Explain <concept> in simple English with a tiny example that is NOT from my project. Then ask me one question to check I understood."
Examples of <concept>: Lua scripts in Redis; why @Transactional is ignored in self-invocation; CountDownLatch; AOP @Around; Kafka consumer group;
transactional outbox; FOR UPDATE SKIP LOCKED; circuit breaker states; JWT act claim; histogram_quantile.

## 3. Review (no changes)
"Mode: MENTOR. Review these files: <paste 1-3 files>. Don't change code. List PROBLEMS first (most serious first), then what is good, then the
next step. Check: layer rules, typos in names, SQL vs Java types, missing @Test, transaction boundaries, anything in CORE section G."

## 4. Hint when stuck (after 30 minutes)
"Mode: MENTOR. I am stuck on: <one sentence>. What I tried: <1-2 lines>. Error (first 30 lines): <paste>. Give me ONE hint, not the full answer."

## 5. Debug an error
"This failed when I ran <command>. Output (first error and its 'Caused by'): <paste>. Explain in simple English what it means, list the 3 most likely
causes for THIS project (check ports 5433/6380, versions in CORE section C), and give one command to test each cause."

## 6. Check against the plan
"Here is my STATE.md and the PHASE file. Which 'Done when' items are not met yet? Tell me the smallest next step."

## 7. WRITE mode (boilerplate only)
"Mode: WRITE. Write <Flyway SQL / DTO record / docker-compose service / GitHub Actions workflow / k6 script / README section / Mermaid diagram> for
<what>. Follow CORE decisions and ports. After the code, explain each part in 3 short lines and tell me how to verify."

## 8. Verify an answer (use when something looks new or suspicious)
"You used <class/property/artifact>. Which official doc page documents it for Spring Boot 3.5.6? If you are not sure, say NOT SURE and tell me how to check
it. Also tell me if there is a simpler way that uses only things already in the project."

## 9. Make the answer shorter
"Shorter. One step only. No theory. Just the next action and the verification command."

## 10. End of day
"Here is what I did today: <list>. Update my STATE.md checklist (show only the changed lines). Write my 3-line daily note (what I built, what I learned,
one interview answer). Then tell me the first task for tomorrow."

## 11. Interview practice
"Mode: MENTOR. Act as an interviewer for a Java/Spring Boot backend role. Topic: <Saga / idempotency / Redis Lua / Kafka outbox / OAuth token exchange>.
Ask ONE question at a time. After my answer, tell me what was weak in simple English and give a better 2-sentence answer."

## 12. When Gemini forgets the rules (long chat)
"Reminder: Mode MENTOR, simple English, hints before answers, no code in budget-service/orchestrator-service/common idempotency/auth config unless I say PAIR or WRITE,
no Co-Authored-By, only versions from the core context. Repeat the next step in one line."

## 13. New chat resume
Paste CORE + STATE + PHASE, then: "Resume. My last finished item is <item>. My next item is <item>. Give me the next ONE step."

## 14. Safe-command check (before running anything that deletes or resets)
"I plan to run: <command>. Explain what it removes or changes, whether it can touch my other project (wedmatch) or my data, and a safer alternative."
