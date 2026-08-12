# ATM CLI

A Java 21 + Spring Boot command-line ATM simulation with in-memory banking, partial transfers, and automatic debt settlement. Requires Java 21+ and internet access (Maven Wrapper downloads dependencies on first run). No local Maven install needed.

## Build & Test

```bash
# Build and run
./start.sh

# Run tests only
./mvnw test

# Build only (creates target/atm-cli-1.0.0.jar)
./mvnw clean package -q
```

`start.sh` is a thin shell script that builds the project (`./mvnw clean package -q`) and launches the fat jar.

## Example Session

```
$ login Alice
Hello, Alice!
Your balance is $0

$ deposit 100
Your balance is $100

$ logout
Goodbye, Alice!

$ login Bob
Hello, Bob!
Your balance is $0

$ deposit 80
Your balance is $80

$ transfer Alice 50
Transferred $50 to Alice
Your balance is $30

$ transfer Alice 100
Transferred $30 to Alice
Your balance is $0
Owed $70 to Alice

$ deposit 30
Transferred $30 to Alice
Your balance is $0
Owed $40 to Alice

$ logout
Goodbye, Bob!

$ login Alice
Hello, Alice!
Your balance is $210
Owed $40 from Bob

$ transfer Bob 30
Your balance is $210
Owed $10 from Bob

$ logout
Goodbye, Alice!

$ login Bob
Hello, Bob!
Your balance is $0
Owed $10 to Alice

$ deposit 100
Transferred $10 to Alice
Your balance is $90

$ logout
Goodbye, Bob!
```

## Architecture

```text
com.atm
├── AtmApplication.java              # Spring Boot entry point, dotenv loading
├── entities/
│   ├── Customer.java                # @Builder record: name, balance (long cents), debt list
│   └── Debt.java                    # record: creditor, debtor, amount (long cents)
├── dto/
│   ├── DepositResult.java           # deposit response: customer + settlement list
│   └── TransferOutcome.java         # sealed interface: FullTransfer | PartialWithDebt | NoTransferDebtOnly
├── exceptions/
│   ├── AtmException.java            # base exception (extends RuntimeException)
│   ├── CustomerNotFoundException.java
│   ├── InsufficientBalanceException.java
│   ├── InvalidAmountException.java
│   └── SelfTransferException.java
├── services/
│   ├── CustomerService.java         # interface: login, findByName
│   ├── CustomerServiceImpl.java     # @Service impl, @Slf4j, @RequiredArgsConstructor
│   ├── AccountService.java          # interface: withdraw, deposit, transfer
│   └── AccountServiceImpl.java      # @Service impl, @Slf4j, @RequiredArgsConstructor
├── repositories/
│   └── CustomerRepository.java      # @Repository, ConcurrentHashMap-backed, interface impl inline
└── cli/
    ├── AtmCli.java                  # @Component CommandLineRunner, centralized exception handling
    ├── CommandParser.java           # @Component, parses input into command DTOs
    ├── Command.java                 # interface with Login | Deposit | Withdraw | Transfer | Logout records
    └── OutputFormatter.java         # @Component, formats balance/debt output
```

**Layers** (inner → outer):

1. **entities**: Plain Java records — `Customer` and `Debt`. `Customer` uses `@Builder` for immutable construction. Zero framework annotations.
2. **dto**: Return types shared between services and CLI — `DepositResult` and `TransferOutcome`. Clean separation from domain entities.
3. **exceptions**: Custom exception hierarchy extending `AtmException` (matching the journalize pattern of `RuntimeException` subclasses per error condition).
4. **services**: Two services with interfaces — clean separation of concerns:
   - `CustomerService` / `CustomerServiceImpl` — account lifecycle (login, find by name)
   - `AccountService` / `AccountServiceImpl` — deposit, withdraw, transfer orchestration + debt settlement logic
5. **repositories**: Single class with inline interface. `ConcurrentHashMap`-backed in-memory store with `saveAll()` for atomic multi-customer writes.
6. **cli**: Thin layer — parses stdin, calls services via interfaces, formats output. Centralized exception handling in a single `try/catch(AtmException)` block (equivalent to `@RestControllerAdvice` in web projects).

**SOLID alignment:**

- **S (Single Responsibility)** — `CustomerServiceImpl` handles account lifecycle. `AccountServiceImpl` handles transactions + debt settlement. Each class has one reason to change.
- **O (Open/Closed)** — `CustomerService` and `AccountService` are interfaces. New behavior (e.g., fees, interest) can be added via new implementations without modifying callers.
- **L (Liskov Substitution)** — `CustomerServiceImpl` and `AccountServiceImpl` are fully substitutable for their interfaces.
- **I (Interface Segregation)** — `CustomerService` has 2 methods, `AccountService` has 3 methods. No client is forced to depend on methods it doesn't use.
- **D (Dependency Inversion)** — CLI depends on `CustomerService` / `AccountService` interfaces, not `*Impl` classes. `AccountServiceImpl` depends on `CustomerService` interface, not `CustomerServiceImpl`.

## Design Decisions

### Money: `long` cents

All monetary values are stored as `long` cents internally. This eliminates floating-point rounding bugs entirely — integer arithmetic on cents is exact. Display conversion (`cents / 100`) is a single division at the output boundary. `BigDecimal` would also work but adds more ceremony for zero benefit in a domain where amounts are small whole-dollar values.

### Debt mechanic

This was the trickiest part of the spec. Here's how it works:

**Partial transfer**: When a transfer exceeds the sender's balance, the sender transfers whatever they have and records the shortfall as a `Debt` entry (`creditor=target, debtor=sender`). The target's balance is credited for the *full* intended amount immediately — debt represents a ledger note that the creditor is owed money, not a delayed receipt of funds.

**Auto-settlement on deposit**: When a debtor deposits money, `AccountServiceImpl` scans their debts and settles them before adding the remainder to the visible balance. Each settlement actually moves money to the creditor's balance. The deposit output reports `Transferred $X to Y` for each settled debt.

**Creditor-to-debtor transfer**: When a creditor initiates a `transfer` to someone who owes them money, it reduces the existing debt instead of creating new money movement. No balance changes occur on either side — just the debt note is reduced or cleared.

Walkthrough of the transcript's key moment:
1. Bob has $30, owes Alice $70 (debt record: creditor=Alice, debtor=Bob, amount=$70)
2. Alice's balance shows $210 — this already includes the $70 Bob owes (she was credited up front)
3. Bob deposits $30 → system finds debt ($70 to Alice), settles $30 of it → Alice gets $30 (now $240 total from Alice's perspective when she next logs in), debt reduced to $40
4. Alice transfers $30 to Bob → system finds Bob owes Alice $40 → reduces debt to $10, no money moves

### Exception handling pattern

Mirrors journalize's approach: custom `RuntimeException` subclasses (`AtmException` → `CustomerNotFoundException`, `InsufficientBalanceException`, etc.) thrown from the service layer. The CLI loop has a single `catch (AtmException e)` block that formats errors uniformly — equivalent to `@RestControllerAdvice` in your web projects but adapted for a CLI where HTTP status codes don't apply.

### Lombok usage

- `@Slf4j` on all service classes and `AtmCli` (matches journalize)
- `@RequiredArgsConstructor` for constructor injection (matches journalize)
- `@Builder` on `Customer` record for immutable construction with defaults
- `@NonNull` on record components for null validation
- Lombok 1.18.46 explicitly pinned (JDK 26 compatible, produces the same `Unsafe` deprecation warnings as journalize)

### Username case sensitivity

Usernames are case-sensitive — `Alice` and `alice` are different customers. This keeps the implementation simple and matches the transcript where names are consistently capitalized.

### Negative/zero amounts

All transaction commands reject zero and negative amounts via `InvalidAmountException`. Withdraw requests for more than the available balance throw `InsufficientBalanceException`.

### Invalid commands

Blank lines and unrecognized commands are silently ignored, matching the transcript's behavior where there's no error output for unexpected input.

### Withdraw cannot overdraw

Withdrawals are capped at the available balance — no debt is created on withdrawal (only on transfers). This is a deliberate choice: debt is a transfer-specific concept in this system.

### CLI vs web UI

Chosen as a CLI for scope reasons — the value is in the business logic (service layer). The same services could be exposed via REST with a thin controller layer and no changes to domain, repository, or service code. The exception hierarchy is deliberately decoupled from HTTP semantics.

## Testing

Focus on service-layer unit tests (JUnit 5), prioritizing the debt/IOU logic:

- **Customer lifecycle**: login, existing customer preservation, not-found errors
- **Deposit/Withdraw**: happy paths, negative/zero amounts, insufficient balance
- **Transfer**: full transfer, partial transfer + debt creation, self-transfer, unknown target
- **Debt settlement**: auto-settlement on deposit (full and partial), multiple creditors
- **Creditor-to-debtor**: full and partial debt reduction via transfer
- **Full transcript replay**: verifies every balance and debt number against the reference transcript

Run tests:

```bash
./mvnw test
```
