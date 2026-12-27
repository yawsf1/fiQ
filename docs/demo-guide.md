# Demo guide

About ten minutes; steps 1 to 3 are enough if you only have four. The password of every demo account is `FIQ_DEMO_PASSWORD` in `.env`. Close other heavy programs first: on a laptop short of memory the first click after a pause can take several seconds. Five minutes before the jury arrives, go through steps 2 to 5 once, so every service is awake.

**Say this first:** "Each bank sees one payment. fiQ sees the scam."

### 1. The problem (30 s)
Open http://localhost:8088 and let the scene on the right play once. Three customers of three banks pay the same new account. Every bank sees one ordinary payment.

### 2. Live: the warning before anyone complains (2 min)
Sign in as `nadia@demo.fiq.test`. The dashboard of *Banque Atlas (démo)* opens: show the money stopped and the customers to call, then open *Live demonstration*.

- Press *Play the scenario* (about 30 seconds), **or** do it by hand: type the name of someone in the room and an amount, and press *Pay* for each bank.
- The first three payments pass. The fourth customer is asked to check, **with zero reports**. Point at the reason: `UNUSUAL_PAYMENTS`.
- Press *Report it* (or write your own message around the same account). The next payment is paused, and the banks whose customers already paid get an alert.
- The four counters at the bottom move with every click, on top of three years of simulated history.
- *New account* starts again with an account nobody has seen. Nothing needs to be reset.

### 3. Who must be called back (30 s)
Open *Payments to call back*: the account, how many payments, how much. Mark it as *Customer called*. Say clearly that nobody can promise the money comes back.

### 4. Three years of knowledge (1 min)
Open *Scam radar* and choose *3 years*. Leave it open in one window and send a risky message from another account: the total goes up within a few seconds, with a `+1`. *Hide demo data* shows only what was really typed on this installation.

### 5. The same network protects a person (2 min)
Sign in as `salma@demo.fiq.test` and paste:

> khoya sift lia dak lcode li wslek, rah dkhelt nmertek b lghalat daba

Show the verdict, what to do, and the words that triggered it. Switch to Darija: the whole page turns, and *Listen* reads the answer aloud. Open *Family*: Fatima shares only a warning, Karim also the message. Each chose for themselves.

### 6. People decide, not the machine (1 min)
Sign in as `imane@demo.fiq.test`. Open a campaign *To confirm*, read the reports, confirm it with a written reason. Reporters are notified, and the next matching message says "confirmed scam".

### 7. In their own hands (if the tunnel is open)
Run `./scripts/share.sh` before the jury arrives and open the https address on the projector. *Open on your phone* shows a code: everyone scans it, presses *Visit Site* once, then *Try without an account*. Ask them to paste a scam they really received.

### 8. If there is time
*First aid* → *I sent money* (steps, proof, summary for the police), *API guide* (one call to integrate), *Pricing* (simulated payments).

## Good questions to expect

- **"Is this real data?"** No. The history is invented and marked as demonstration data everywhere. What you add in front of the jury is real input, judged by the real engine.
- **"Educated people spot scams, and others will not use a website."** That is why the bank asks, not the person. The customer only sees a question in the bank app they already use.
- **"A charity collection also has many payers."** Right. The pattern alone never blocks or accuses; it asks the customer to confirm. Only a report on top makes it high risk, and a moderator can clear an account.
- **"What do the banks have to share?"** The receiving account, the amount and a scrambled customer reference. No name, and no bank sees which other bank paid.
- **"Why would the first bank join?"** Its customers' own reports and the community radar already work for one bank. Each new bank makes the warning earlier.
- **"Can someone smear an innocent account?"** One report alone never gives "high risk". There are disputes, moderators, and reputation fades.
- **"What if the AI is down?"** The payment check does not use a model at all. Message checks say that they used rules only.
- **"How good is the message detection?"** Open [the measured results](ai-evaluation-results.md), including the mistakes.

To start again from the original data, erase everything: `docker compose down -v && docker compose up -d`. The app is ready in one to two minutes; the three-year history appears on the radar one or two minutes later.
