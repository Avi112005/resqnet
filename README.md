# ResQNet — AI Disaster Response and Resource Allocation

B.Tech Project Based Learning, ITM Vocational University (CSE, Semester 7).

Team: Adithyan Vijayan · Nisarg Makwana · Harshrajsinhji Gohil · Nidhi Pandey · Avi Singh
Guide: Dr. Nitesh Sureja

## Architecture (report Figure 4.1)

```
React.js frontend  ──REST/JSON + JWT──▶  Spring Boot backend  ──JPA──▶  PostgreSQL
   (frontend/, :5173)                       (backend/, :8080)
                                                  │ POST /predict
                                                  ▼
                                          Flask AI service (ai-service/, :5000)
                                          Random Forest · 300 trees
```

| Folder | Part | Tech |
|---|---|---|
| `frontend/` | Web app: the screens in Chapter 5 of the report | React 18, React Router, Vite |
| `backend/` | REST API, security, business rules, database | Java 17, Spring Boot 3.5, Spring Security + JWT, Spring Data JPA, PostgreSQL |
| `ai-service/` | Priority prediction and resource recommendation | Python, Flask, scikit-learn, pandas |

## Security

A security review covering SQL injection, XSS, authentication and dependencies, with a plan for moving sign-in to Supabase Auth, is in **[SECURITY.md](SECURITY.md)**.

## Live deployment

To put the project online with Supabase, Render and Vercel, see **[DEPLOY.md](DEPLOY.md)**.

## Requirements

- JDK 17, Node.js 18 or later, Python 3.10 or later.
- PostgreSQL 14 or later (optional: the backend can also run on an in-memory H2 database).
- Maven is **not** needed, because the backend includes the Maven Wrapper (`mvnw.cmd`).

## Quick start (all three parts)

```powershell
.\start-all.ps1 -H2
```

This opens three windows: AI service, backend and frontend. Then open http://localhost:5173.
Without `-H2` the backend uses PostgreSQL (see the PostgreSQL section below).

Accounts created on the first start:

| Role | Username | Password | Created by |
|---|---|---|---|
| Administrator | `admin.vadodara` | `admin@123` (temporary: you must choose a new one at first sign-in) | always (set `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `ADMIN_DISTRICT` to change) |
| Field worker | `field.vadodara` | `field@123` | sample data only |

**Sample data:**
- On the first start, the backend loads sample stock, 8 incidents across Gujarat and their allocations, so the screens are not empty in a demonstration.
- The data goes through the same records as real use, so the stock history adds up.
- To start with an empty system instead, set `SEED_DEMO_DATA=false` before the first start.

The administrator can add more users on the **Admin** page.

## Run each part yourself

**1. AI service**

```powershell
cd ai-service
pip install -r requirements.txt
python model\train_priority_model.py
python app.py
```

`python model\train_priority_model.py` trains the model and writes `priority_model.pkl`, `metrics.json` and `disaster_records.csv`. It only needs to run once.

Test it:

```powershell
Invoke-RestMethod -Method Post http://localhost:5000/predict -ContentType 'application/json' -Body '{"disaster_type":"Flood","severity":"High","people_affected":1200,"location_risk_score":4}'
```

The answer is `priority_level` P1 with probabilities P1 0.90, P2 0.09 and P3 0.01. The suggested resources are 2,400 food packets, 480 water cans, 48 medical kits and 24 rescue personnel, the same as Appendix B of the report.

**2. Backend**

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=h2"
```

The command above uses the H2 database. For PostgreSQL, leave out the profile: `.\mvnw.cmd spring-boot:run`.
To run the tests: `.\mvnw.cmd test` (27 tests) and, in `ai-service`, `python -m unittest test_app.py` (10 tests; they use a temporary copy of the model folder).

If `java -version` shows a version other than 17, set JAVA_HOME first, for example:
`$env:JAVA_HOME='C:\Program Files\Java\jdk-17'`.

**3. Frontend**

```powershell
cd frontend
npm install
npm run dev
```

The frontend calls the backend at `http://localhost:8080`; set `VITE_API_URL` to use another address. All data on every screen comes from the backend: there is no fixed or sample data in the frontend. The top bar shows `LIVE` when the AI service is reachable and `AI OFFLINE` when it is not.

## PostgreSQL

Create the database and user once. psql asks for your postgres password:

```powershell
& "C:\Program Files\PostgreSQL\16\bin\psql.exe" -U postgres -f backend\db\setup.sql
```

This creates the user `resqnet` (password `resqnet`) and the database `resqnet`. The backend creates the tables on its first start and loads the demo data.
Other settings come from these environment variables: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `AI_URL`, `CORS_ORIGINS`, `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `ADMIN_DISTRICT` and `SEED_DEMO_DATA` (see `backend/src/main/resources/application.yml`).

Tables:
- **Core records:** `users`, `incidents`, `incident_recommendations`, `resources`, `allocations` and `stock_additions`.
- **Reference data:** `districts` (all 33 districts of Gujarat, loaded from `backend/src/main/resources/data/districts.csv`) and `severity_levels`.

## Features

**Incidents**
- **Report:** report an incident. The AI shows a live priority and resource preview while you type.
- **Update report:** for when the situation changes. The reporter or an administrator can update an active report. The AI assesses it again with the current settings, and every change is kept in the incident's **Report history** (who, when, what changed, and the priority before and after).
- **Resolve:** marking an incident resolved records who resolved it and when.
- **Incident list:** field workers see their own district first and can switch to all districts.

**Dashboard**
- **Summary cards:** P1 count, active incidents, people affected, lowest stock, and allocations in the last 24 hours.
- **Queue and map:** the incident queue sorted by AI priority, and a status grid of all 33 districts.
- **Charts (Chart.js):**
  - active incidents by disaster type, stacked by priority;
  - stock left over the last 72 hours, rebuilt from the stock history.
- **New-P1 alert:** on every page, when an incident becomes P1 (new, or upgraded after an update), a red banner appears and a short sound plays. The tab title also shows "(1) New P1".

**AI that learns from use**
- **Check the AI's priority:** on an incident's page, an administrator can confirm the AI's priority, or correct it to P1, P2 or P3. A correction needs a reason. The AI's original prediction is always kept and shown, for example "AI said P2 · corrected to P1 by admin.vadodara".
- **Training data:** confirmed and corrected incidents become training data. Updating a report later clears its verification, because the AI assesses it again.
- **Retrain model** (Admin page, at least 3 verified incidents):
  - trains a new model version on the original synthetic dataset plus the verified incidents, with verified incidents weighted ×3;
  - tests every version on the same held-out 20% of the synthetic data, so accuracy can be compared fairly;
  - makes the new version active.
- **Model versions:** all versions are listed with date, who trained them, training data, test accuracy, cross-validation and P1 recall. **Use this** switches back to any earlier version (rollback).
- **Where the files are:** `ai-service/model/versions/v<N>/`, with the active version in `ai-service/model/active.json`. **v1 is the model from the project report.**

**Accounts**
- New accounts and passwords reset by an administrator are temporary. The person must choose their own at the next sign-in; until then the API refuses everything else.
- Anyone can change their own password with **Password** in the top bar.

## Admin page

Administrators can:
- **Manage users:** create users (administrators or field workers), reset their passwords, and enable or disable them. Disabling a user takes effect at once. You cannot disable your own account or the last active administrator.
- **Change severity multipliers:** Low, Medium and High.
- **Change resource rates:** the rate per person and the minimum per incident for each resource type.
- **Add resource types:** for example, Blankets.
- **See the AI model's details:** test accuracy, cross-validation score, P1 recall and feature importance.

Changes apply to incidents reported from then on. Each incident keeps the multiplier and resource suggestions it was assessed with, so past records stay accurate.

## REST API (report Table 4.3)

Every endpoint except login and health needs `Authorization: Bearer <token>`.

| Method | Endpoint | Who | Description |
|---|---|---|---|
| POST | `/api/auth/login` | everyone | `{username, password, role}` → `{token, user}`; `user.mustChangePassword` says if a new password is needed |
| GET | `/api/auth/me` | signed in | the signed-in user |
| POST | `/api/auth/change-password` | signed in | `{currentPassword, newPassword}` |
| GET | `/api/meta` | signed in | disaster types, severities, districts and AI model details |
| GET | `/api/incidents?status=ACTIVE\|RESOLVED\|ALL&district=` | signed in | incidents, most urgent first; optional district filter |
| POST | `/api/incidents` | signed in | report an incident; the AI service sets the priority and suggested resources |
| GET | `/api/incidents/{id}` | signed in | one incident |
| PUT | `/api/incidents/{id}` | reporter or admin | update an active report; the AI assesses it again |
| GET | `/api/incidents/{id}/updates` | signed in | the report's change history |
| PUT | `/api/incidents/{id}/priority` | admin | `{priority, reason}`: confirm or correct the AI's priority (reason required for a correction) |
| GET | `/api/model` | admin | model versions plus how many verified incidents and corrections exist |
| POST | `/api/model/retrain` | admin | train a new model version with all verified incidents and make it active |
| POST | `/api/model/versions/{n}/activate` | admin | switch to another model version (rollback) |
| PATCH | `/api/incidents/{id}/resolve` | admin | mark resolved (records who and when) |
| POST | `/api/predict` | signed in | priority and resource preview for the report form (nothing saved) |
| GET | `/api/resources` | signed in | inventory with rates |
| POST | `/api/resources` | admin | add stock `{resourceId, quantity}` |
| POST | `/api/resources/types` | admin | new resource type `{resourceType, initialQuantity, ratePerPerson, minQuantity}` |
| PUT | `/api/resources/{id}/rate` | admin | `{ratePerPerson, minQuantity}` |
| GET | `/api/resources/history` | signed in | stock additions and allocations |
| POST | `/api/allocations` | admin | `{incidentId, items:[{resourceId, quantity}]}`; all or nothing, checked against stock |
| GET | `/api/allocations`, `/api/allocations/{incidentId}` | signed in | allocation history |
| GET / POST | `/api/users` | admin | list or create accounts |
| PATCH | `/api/users/{id}` | admin | `{active}` or `{password}` |
| PUT | `/api/settings/severity/{name}` | admin | `{multiplier}` |
| POST | `/predict` (Flask, :5000) | backend | Random Forest priority and resource recommendation using the rates the backend sends |
| GET | `/model-info` (Flask) | backend | the active model version, details and evaluation metrics |
| GET | `/model-versions`, POST `/retrain`, POST `/model-versions/{n}/activate` (Flask) | backend | versions, retraining and rollback |

Errors come back as `{"message": "..."}` with status 400, 401, 403, 404 or 409.
If the AI service is not running, the backend still saves reports. They are clearly labelled "Fallback rule · AI service offline" and use the urgency rule the training data was labelled with.

## Business rules

- **Priority:** Random Forest on disaster type, severity, people affected and the district's location risk (1–5).
- **Recommendation (Table 4.2):** `ceil(people × rate per person × severity multiplier)`, at least the resource's minimum.
- **Default rates:**
  - food packets 1 per person;
  - water cans 0.2;
  - medical kits 0.02;
  - rescue personnel 0.01, with a minimum of 2.
- **Default severity multipliers:** Low 1.0, Medium 1.5, High 2.0. Administrators can change all of these.
- **Allocation:** cannot exceed available stock. All items are saved together or none are, and resolved incidents cannot receive allocations.
- **Roles:**
  - field workers can report incidents and view them;
  - administrators can also allocate, resolve, manage stock, users and settings.
