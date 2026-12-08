# QurbPay engineering instructions

Use Kotlin, Compose and a pinned Gradle wrapper for Android. Keep the domain and URI parser independently testable. Keep live payment adapters disabled until the relevant partner approvals and status integration are in place. Use synthetic fixtures, endpoints and accounts throughout development. Never execute real financial transactions during development or testing.

Keep permissions minimal. Leave banking authentication in the authorised UI. Never collect PINs, OTPs or bank credentials. Avoid exposing sensitive data in logs, backups, Git or fixtures. Treat inputs and transport callbacks as untrusted. Only authoritative, correlated evidence establishes success. Never automatically resubmit payments across channels after an ambiguous outcome.

At each implementation milestone build, test, inspect security, fix findings and update the documentation. Record expected and observed results separately. Keep scoped Git checkpoints where the repository supports them. Obtain approval for destructive actions, spending, external communications and production integration.
