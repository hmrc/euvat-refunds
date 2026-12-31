
# euvat-refunds

Allows businesses and their agents to claim refunds on VAT paid in other EU member states. Traders or their agents have
the ability to complete amendments to claims submitted.

## Developer setup
[Developer setup](https://confluence.tools.tax.service.gov.uk/display/RBD/Local+Machine+Setup+to+run+and+connect+to+Oracle+database)

## Running the service locally

- Service Manager for EUVAT: `sm2 --start EUVAT_ALL`

- To check libraries update, run all tests and coverage: `./run_all_tests.sh`

- To start the server locally: `sbt run` or `sbt run 18502`

- To execute the scala formatter: `./run_fmt_checks.sh`

## Initiating an agent client download

`GET /euvat-refunds/agents/client-download` requires an authenticated agent enrolment. It initiates the EUVAT client
download using the authenticated credential and agent identifiers, and returns JSON containing
`browserInvocationInterval` and `businessServiceIntervals` in milliseconds. If the upstream response XML is missing
or invalid, the intervals default to `1000` and `[1000, 5000]` respectively. Upstream request failures are not defaulted.

## Searching an agent's clients

`GET /euvat-refunds/agents/client-list/search` requires an authenticated agent and exactly one non-empty query
parameter: `name`, `vrn`, or `agent_ref`. Name and reference searches accept `start` (non-negative, default 0),
`count` (positive, default 30), and `order` (`ASC` or `DESC`, default `ASC`); the sort column is 0 for name and 2
for agent reference. VRN searches
do not use these pagination parameters. The response has a `clients` array with `clientName`, `vatRegistrationNumber`, and
`clientReference`, and a `totalCount`. VAT registration numbers are strings so leading zeroes are preserved.

The cache proxy or stub must implement `/euvat/agent/client-list/search`, authenticate the forwarded request, and
select the appropriate stored procedure. The RA11.0 client-list page is owned by the frontend service.

### License

This code is /open source software licensed under the [Apache 2.0 License]("http://www.apache.org/licenses/LICENSE-2.0.html").
