# Known limitations

**Detection**
- Without an AI key, fiQ missed about two in ten scams it had never seen in our last test, and four in ten in a stranger one. It answered *not sure* to most of them, but called one of the 47 scams in the last test low risk. See [evaluation](ai-evaluation.md).
- The library of known scams was written by us from public descriptions of Moroccan scams. It is not a collection of real messages.
- Groq has answered a handful of live messages here. Its accuracy has not been measured, and OpenRouter was only tested against a local server that speaks the same protocol.
- Voice notes need a Groq key. Without one, or when fewer than four words are heard, fiQ asks the person to type what was said.
- A message with a link to a site fiQ does not know is never called safe. It says "not known", which is honest but less reassuring for a harmless link.
- Text recognition works on clear screenshots. Handwriting, stylised fonts and mixed right-to-left layouts are read poorly.
- A rewritten or translated scam is linked only when fiQ is sure what to call both messages. On 60 messages it had never seen, it named 31, all correctly, and linked 7 of the 30 pairs. Two messages with the same name tell the same scam, not necessarily from the same people.
- Questions: fiQ recognised 48 of 54 questions it had never seen and answered one wrong question. The same author wrote the examples and the test. Answers are general advice, not yet reviewed by a bank or the police.

**Knowledge**
- All campaigns, reports, banks and people in the three-year history are invented. The growth, seasons and amounts are plausible guesses, not statistics about Morocco. Nothing is connected to a bank, operator, police or CNDP source.
- First-aid advice and the contacts it names (for example e-blagh.ma) must be confirmed by the institutions before real use.
- Reputation depends on honest reports. Three coordinated accounts can open a *candidate* campaign. They cannot verify it.

**Payments**
- The unusual-payments pattern (3 other payers, 3 banks, 2 hours, an account first seen less than 48 hours ago) uses thresholds we chose. They were not tuned on real bank data, so the false-alarm rate is unknown. A popular new shop or a collection can trigger it, which is why it only asks the customer to confirm.
- A criminal who waits 48 hours, or uses many accounts, avoids the pattern. Reports still apply.
- The pattern needs at least three connected banks. Real use needs agreements between banks and an opinion from the CNDP and Bank Al-Maghrib.
- An alert tells a bank that its customer paid. It cannot stop or recall the transfer.
- Subscriptions are simulated: no tax, proration, legal invoice, webhook or bank reconciliation. Enterprise is a contact, not a purchase.

**Platform**
- Runs on one machine without high availability, backups or a secret manager.
- Visitors without an account are limited by network address, so people behind one shared address share those limits. Signed-in people and API keys also have their own.
- Internal tokens use one shared secret. Larger deployments should use asymmetric keys or mutual TLS.
- Google Safe Browsing was tested against a local imitation, not with a real key, and is free only for non-commercial use.
- OIDC was configured but not tried with a real provider.
- Email wording covers four languages, but real delivery (SPF, DKIM, bounces) is not set up.
- Accounts cannot yet be deleted by their owner. Submissions and incidents can.

**Phones**
- *Share → fiQ* needs Android, https and fiQ added to the home screen. iPhones do not let web apps receive shared content, so people there copy and press *Paste*.
- *Listen* uses the voices of the device. It is hidden when there is none for the language. No device has a Darija voice, so an Arabic one reads it.
- The public address for phones goes through ngrok's free plan: a warning page on the first visit, a monthly traffic limit, and this computer must stay on.
- Guest accounts are for the demonstration. They are not deleted automatically.

**Translations** into Arabic and Darija were written with care but not reviewed by a professional translator. Darija has no official spelling; ours follows the most common way of writing it in Arabic letters.
