# HarenaSQL

HarenaSQL is an educational relational database project written in Java. It provides a SQL-inspired query language, file-based storage, and tabular query results in the terminal.

## Screenshot

![HarenaSQL server and client running database queries](images/screenshoot.png)

## Features

- Create databases and tables, select the active database, and list available databases and tables.
- Define columns using the `String`, `int`, `double`, and `Date` types.
- Insert, update, and delete records, with data preserved between sessions.
- Select all columns or specific columns, with display aliases.
- Filter records by equality using `where`, `and`, and `or`.
- Sort results in ascending or descending order with `order by`, and select a range of rows with `limite`.
- Calculate `sum`, `avg`, `min`, and `max` on numeric columns.
- Run an interactive Java client with an ASCII welcome banner and project description.
- Display each connecting client's IP address in the server terminal.

Tables are represented by Java classes generated and compiled when each table is created. The engine uses reflection to convert stored rows into objects and access their columns.

## Requirements

A **JDK 8 or later**, with `java` and `javac` available in your `PATH`, and a POSIX shell, such as those available on Linux or macOS. The scripts also support `JAVA_HOME` when it is set.

The project uses the Java standard library. No external database or Java dependencies need to be downloaded.

## Getting started

The connection uses port `5000`. Configure the server's bind address in `src/Server.java` and the client's destination address in `src/Client.java` to match your environment. You can also override these addresses with the `harenasql.host` Java system property. For example, prefix each launch command with `JAVA_TOOL_OPTIONS=-Dharenasql.host=127.0.0.1` to run both programs on a single machine.

From the project directory, start the server in one terminal:

```sh
sh scripts/run.sh server
```

Then start the client in a second terminal:

```sh
sh scripts/run.sh client
```

The two programs run separately. The script compiles the sources into `build/classes` and prepares the `runtime/` directory. The server logs each new client's IP address. The client shows a HarenaSQL ASCII banner and a short project description, followed by a prompt on the same line as your input:

```text
[HarenaSQL]> show databases
```

Enter `exit` or `quit` to close the client. Press `Ctrl+C` to stop the server. To compile without starting either program:

```sh
sh scripts/build.sh
```

## Example session

Enter one command per line. Write keywords in lowercase, and preserve the case of Java types and table names. Table definitions place the type before each column name. Separate values with commas, enter strings directly, and use the `YYYY-MM-DD` format for dates.

```sql
create database shop
use shop
create table Product (String name, double price, int stock, Date added)
insert into Product values (Keyboard,49.90,12,2026-01-10)
insert into Product values (Mouse,19.50,25,2026-01-11)
insert into Product values (Monitor,179.99,7,2026-01-12)
show databases
show tables
select * from Product
select name item,price from Product
select * from Product where stock=12
select * from Product where stock=12 or stock=7
select * from Product where name=Keyboard and stock=12
select name,price from Product order by price asc
select name,price from Product order by price desc
select * from Product limite 1 2
select sum(price) total from Product
select avg(price) average from Product
select min(price) minimum from Product
select max(price) maximum from Product
exit
```

`limite 1 2` displays rows 1 through 2, inclusive. Place aliases immediately after the column name or function: `name item`, `sum(price) total`.

A demonstration using fictional data is provided in `examples/demo.sql`. On a fresh installation, with the server already running, execute it in a second terminal:

```sh
sh scripts/run.sh client < examples/demo.sql
```

To query an existing database in a later session:

```sql
use shop
select * from Product
```

## Updating and deleting records

Use `update <table> set <column>=<value>` to change one or more columns. Add `where` to select the records to update:

```sql
update Product set price=39.90,stock=15 where name=Keyboard
update Product set added=2026-02-28 where stock=15 or name=Mouse
```

Use `delete from <table>` to remove records, optionally filtered with `where`:

```sql
delete from Product where name=Mouse and stock=25
```

The filters use the same equality comparisons, `and`, and `or` as `select`. `and` takes precedence over `or`. Values follow the same format as inserts: strings are entered directly and dates use `YYYY-MM-DD`. The new commands also accept uppercase keywords, such as `UPDATE Product SET stock=15 WHERE name=Keyboard`.

Without `where`, the command applies to every record in the table:

```sql
update Product set stock=0
delete from Product
```

Each command reports the number of rows updated or deleted. Column names, values, and filters are validated before writing; rejected statements leave the stored data unchanged. The engine preserves the internal table record, so a table remains ready for new inserts after all user records have been deleted.

## Client sessions

Each connection has its own active database. Start with `use shop`, or create a database, then enter queries after the `[HarenaSQL]> ` prompt. Client queries are executed sequentially against the shared storage.

## Project structure

```text
src/
  Server.java               TCP server
  Client.java               Terminal client
  myobjects/
    query/                  Query parsing and execution
    database/               Database and table management
    classcreator/           Table class generation and compilation
    writer/                 Record reading and writing
    table/                  Result formatting
    colonne/                Columns and aggregates
    comparaison/            Object comparison
    dual/                   Single-column results
    inserable/              Base class for records
  partieSocket/             Client and server connection handling
scripts/                    Build, launch, and test scripts
examples/demo.sql           Demonstration session
images/screenshoot.png      Application screenshot
tests/                      Automated checks
```

The scripts create `runtime/db.db` as the database catalog, followed by a directory for each database containing its `.tb` table catalog, `.data` records, and `.class` table classes. Fields in the storage files are separated by `#!#`. The first record in a table is reserved for the engine's internal operation.

`runtime/` and `build/` are ignored by Git. To back up local databases, copy `runtime/` to a private location.

## Tests

```sh
sh scripts/test.sh
```

The tests use a fictional database in a temporary directory. They cover database and table creation, column types, inserts, updates, deletes, projections, filters, sorting, row ranges, aggregates, invalid input, catalog extensions, preservation of data after rejected statements, and reading persisted data in a second Java process.

To test the server and Java client as well, install Python 3 and make sure port `5000` is available. The test uses the `harenasql.host` property to run on `127.0.0.1` independently of the configured addresses. It also checks network updates and deletes, the welcome banner, prompt formatting, and client IP logs:

```sh
python3 tests/socket_test.py
```
