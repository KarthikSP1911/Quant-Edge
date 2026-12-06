# 05 – QuantEdge Explained Simply (for HR, family, non-tech friends)

> Prev: [03-architecture.md](03-architecture.md) · Next: [04-technical-explanation.md](04-technical-explanation.md)

## The one-liner

> "It's a practice app for the stock market. You get pretend money, you can buy and sell real company shares at real prices, and an AI helper explains things – but nobody can lose real money."

Think of it like a **flight simulator, but for investing**.

## What problem does it solve?

- Many beginners are scared to invest because they might **lose real money**.
- Information about a company is **scattered** – price on one site, news on another, charts on a third.
- AI chatbots sometimes **make things up**, and you wouldn't want one touching your money.

## What can a person do in the app?

1. **Sign up** (with email or a Google account). Everyone starts with **$10,000 of pretend money**.
2. **Browse 20 big companies** (Apple, Microsoft, Tesla…) and see price, charts and news.
3. **Buy and sell** – like a game, but with real market prices.
4. **Set smart orders** – e.g. "buy Apple only if it drops to $180". The app watches the price and does it for you.
5. **See your portfolio** – what you own and whether you're up or down.
6. **Chat with an AI helper** – "How is my portfolio doing?"
7. **Ask the AI researcher for a report** – it decides what information to look up and writes a summary. You can also hand it a **chart screenshot** or a company's **PDF report**, or just **ask out loud**.
8. **Top up pretend money** using a **test** payment (no real card is charged).
9. **See a risk forecast** for each company – "calm", "normal" or "stormy" for the coming week – and get a pop-up if something you own is about to get stormy.
10. **Copy holdings from another app** by uploading a screenshot – the app reads it and lets you check every row before anything is saved.
11. **Set alerts** – "tell me if Apple goes above $200" – and get a pop-up (or an email/chat message) when it happens.
12. **Test a trading rule on the past** – e.g. "buy when the short-term average crosses above the long-term one" – and see whether it would have beaten simply holding the whole market.

## Everyday analogies

| Tech word                 | Everyday picture                                                                                                                                                                 |
| ------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Frontend**              | The shop window and the counter – what you see and click                                                                                                                         |
| **Backend**               | The staff in the back room who do the real work                                                                                                                                  |
| **API**                   | The **waiter**: takes your order to the kitchen and brings food back                                                                                                             |
| **Database**              | A **filing cabinet** that remembers every user, order and balance                                                                                                                |
| **Cache (Redis)**         | A **sticky note** by the till with today's prices so staff don't phone the stock exchange for every customer                                                                     |
| **Message queue (Kafka)** | A **conveyor belt**: the price-checker puts "new price" parcels on it, and the order-matcher picks them up one by one – nothing gets lost if the matcher is busy                 |
| **Notifications (SSE)**   | A **shop bell** that rings on your screen the moment your order is completed                                                                                                     |
| **Login token (JWT)**     | A **wristband at a festival** – show it instead of re-proving who you are every time; it expires after 15 minutes                                                                |
| **Refresh token**         | A **membership card** kept safe in your pocket (the browser) that lets you get a new wristband                                                                                   |
| **Docker**                | A **lunchbox** – the app and everything it needs packed so it runs the same anywhere                                                                                             |
| **nginx**                 | The **receptionist** who directs visitors to the right department                                                                                                                |
| **AI model**              | A very well-read intern who can read documents but **must ask a manager (you) before spending money**                                                                            |
| **Multi-agent AI**        | A small **team**: a lead researcher hands charts to a chart expert and company reports to a document expert, and a **fact-checker** compares what they saw with the real numbers |
| **ML risk forecast**      | A **weather forecast** for a stock's price swings next week – it learned from 20 years of history and was tested on years it had never seen                                      |

## Why people can trust it

- **The AI can suggest, but it can't buy.** When you ask it to buy something, a card pops up. Only **your click** makes it happen – like a bank needing your signature.
- **Passwords are scrambled** so even the app's own database can't show them.
- **If someone steals a login "membership card" and uses it twice**, the system notices and logs everyone out.
- **No real money moves.** The payments are in the payment company's **test mode**.
- Every important action (buy, sell, top-up) is **written in a diary** (audit log) so you can see what happened.

## What's special about it?

- It's built like **real finance software**: orders are checked safely so two things can't change your balance at the same moment.
- The AI "researcher" has **limits** (max 8 steps, 2 minutes) so it can't run wild.
- It uses a library of financial news the AI can **look things up in**, so answers are based on sources rather than guesses.
- The AI's reading of a chart is **double-checked against real price data** before it goes in a report.
- A document can't "trick" the AI into trading: the experts that read your files **aren't allowed to do anything**, only report back.
- The risk forecast is **graded honestly** against standard methods – it beats them, and where it's only so-so, the app says so.

## What I learned / what it shows about me (say this to HR)

- I can build a **complete product**: screens, server, database, payments, AI, and deployment setup.
- I care about **safety and correctness**, not just making things work.
- I work in an organised way: small changes, clear messages, automatic checks before code is saved.

## Honest limits (good to mention)

- It's a **learning project** – prices update about every 15 minutes (to respect free data limits), not instantly.
- It isn't live on the internet yet (`TODO: confirm`).
- It's practice money only – it is not financial advice, and neither is the risk forecast.
- Price alerts work behind the scenes, but there's no screen for setting them up yet.

See the technical version: [04-technical-explanation.md](04-technical-explanation.md). Practise saying it aloud with [07-project-pitch.md](07-project-pitch.md).
