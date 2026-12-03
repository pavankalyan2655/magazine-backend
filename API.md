# Backend API

Base URL: `http://localhost:8080/api`

## Database connection

The application requires `MONGO_URI`; it no longer falls back to a local/default MongoDB. Set it before starting the backend:
The backend build and runtime require Java 27.

```powershell
$env:MONGO_URI = "mongodb://<user>:<password>@<host>:27017/telangana_jobs?authSource=admin&directConnection=true"
$env:JWT_SECRET = "<random-secret-at-least-32-characters>"
.\gradlew.bat bootRun
```

Use the MongoDB connection URI supplied by your database provider. `directConnection=true` is suitable for a single MongoDB endpoint; omit it if the provider's URI (for example, an Atlas `mongodb+srv://` URI) does not support it.

## Authentication

For protected endpoints, send:

```http
Authorization: Bearer <token>
```

`POST /auth/signup` and `POST /auth/login` return a token. New accounts receive the `USER` role and can both find work and publish jobs. `ADMIN` remains a separate role. Existing `SEEKER` and `PROVIDER` accounts can also use member features.

## Errors

API errors use a consistent JSON response:

```json
{ "status": 400, "code": "BAD_REQUEST", "message": "Enter a valid 10-digit mobile number." }
```

The `message` is safe to show to users. Unexpected server errors are logged and return a generic retry message without exposing internal details.

## Endpoints

`GET /locations` returns a state-to-district map for all Indian states and union territories. District choices depend on the selected state; signup does not ask for a location.

| Method | Path | Access | Query parameters |
|---|---|---|---|
| POST | `/auth/signup` | Public | — |
| POST | `/auth/login` | Public | — |
| GET | `/auth/me` | Authenticated | — |
| GET | `/locations` | Public | — |
| GET | `/districts` | Public | — |
| GET | `/categories` | Public | — |
| GET | `/stats` | Public | — |
| GET | `/categories/counts` | Public | — |
| POST | `/jobs` | Authenticated member | Optional `lat`, `lng` |
| GET | `/jobs` | Public | Optional `category`, `district`; `page` (default `0`), `size` (default `12`, max `50`) |
| GET | `/jobs/category/{category}` | Public | `page` (default `0`) |
| GET | `/jobs/nearby` | Public | Required `lat`, `lng`; optional `km` (default `10`, max `50`) |
| GET | `/jobs/search` | Public | Optional `q`, `workType`, `page`; `category` and valid `state`/`district` are required |
| GET | `/jobs/{id}` | Public | — |
| GET | `/jobs/{id}/contact` | Authenticated | — |
| POST | `/jobs/{jobId}/comments` | Authenticated member | — |
| GET | `/jobs/{jobId}/comments` | Job owner only | — |
| PUT | `/jobs/{id}` | Authenticated member (owner) | — |
| PUT | `/jobs/{id}/status` | Authenticated member (owner) | — |
| DELETE | `/jobs/{id}` | Authenticated member (owner) | — |
| GET | `/jobs/mine` | Authenticated member | — |
| PUT | `/profile` | Authenticated | Optional `lat`, `lng` |
| GET | `/profile` | Authenticated | — |
| GET | `/seekers/search` | Authenticated member | Optional `state`, `district`, `category`, `lat`, `lng`, `km` (default `25`, max `50`) |
| GET | `/seekers/{userId}/contact` | Authenticated member | — |
| POST | `/applications` | Authenticated member (legacy) | — |
| GET | `/applications/my` | Authenticated member | — |
| GET | `/applications/job/{jobId}` | Job owner only | — |
| PUT | `/applications/{id}/status` | Job owner only | — |
| GET | `/notifications` | Authenticated | — |
| POST | `/reports` | Authenticated | — |
| POST | `/saved/{jobId}` | Authenticated | — |
| GET | `/saved` | Authenticated | — |
| GET | `/admin/reports` | `ADMIN` | — |
| DELETE | `/admin/reports/{id}` | `ADMIN` | — |
| PUT | `/admin/jobs/{id}/remove` | `ADMIN` | — |

## Request bodies

All request bodies are JSON. Endpoints not listed here do not require a body.

### Signup and login

`POST /auth/signup`:

```json
{
  "name": "A Worker",
  "mobile": "9876543210",
  "email": "worker@example.com",
  "password": "password123"
}
```

Email is collected for the account but is not verified. Signup does not accept a role; the backend assigns `USER`.

`POST /auth/login`:

```json
{ "identifier": "9876543210", "password": "password123" }
```

`identifier` can be a registered mobile number or email address.

Location data is based on the [Indian state and district dataset](https://github.com/KTBsomen/Indian-state-district-json), sourced from the Government of India's iGOD portal and distributed under MIT License. See `src/main/resources/LOCATIONS-LICENSE.txt`.

### Jobs and applications

`POST /jobs` (authenticated member) and `PUT /jobs/{id}` (job owner):

```json
{
  "title": "Warehouse helper",
  "category": "Daily Labour",
  "description": "Loading and packing work",
  "state": "Telangana",
  "district": "Hyderabad",
  "paymentType": "DAILY",
  "workType": "FULL_TIME",
  "businessName": "Example Business",
  "contactVisibility": "ON_REQUEST",
  "contactPhone": "9876543210",
  "skills": ["Packing"],
  "salaryMin": 500,
  "salaryMax": 800,
  "vacancies": 2
}
```

For `POST /jobs`, optional `lat` and `lng` query parameters set the job location. Status, owner, publication time, and expiration are assigned by the backend. On update, status and expiration are unchanged.

`PUT /jobs/{id}/status`:

```json
{ "status": "FILLED" }
```

Allowed values: `FILLED`, `CLOSED`.

`POST /jobs/{jobId}/comments` sends a private interest message to the owner. Multiple messages per job are allowed:

```json
{ "message": "I am interested in this job and can start this week.", "contactPhone": "9876543210" }
```

Only the job owner can read messages through `GET /jobs/{jobId}/comments`. Each message includes the sender's name, text, contact number, and submission time.

`PUT /profile`:

```json
{
  "name": "A Worker",
  "state": "Telangana",
  "district": "Hyderabad",
  "category": "Daily Labour",
  "workType": "FULL_TIME",
  "availability": "AVAILABLE",
  "bio": "Experienced warehouse worker",
  "experience": "3 years",
  "expectedSalary": 700,
  "skills": ["Packing", "Loading"],
  "shareContact": true
}
```

`lat` and `lng` may be supplied as query parameters for profile location. User ID and role come from the authenticated account.

`POST /applications`:

```json
{ "jobId": "<job-id>" }
```

`PUT /applications/{id}/status`:

```json
{ "status": "SHORTLISTED" }
```

Allowed values: `SHORTLISTED`, `REJECTED`, `HIRED`.

### Reports

`POST /reports`:

```json
{ "jobId": "<job-id>", "reason": "The job listing appears fraudulent" }
```

`GET /categories` returns the available job categories, including `Information Technology`. `GET /stats` returns `activeJobs`, `registeredMembers`, `publishedJobs`, and `districtsCovered`.
