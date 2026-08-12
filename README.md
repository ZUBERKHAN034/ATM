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
