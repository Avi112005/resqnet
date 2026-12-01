# Deploying ResQNet (Supabase + Render + Vercel)

| Part | Host | Plan |
|---|---|---|
| Database (PostgreSQL) | Supabase | Free |
| AI service (Flask) and backend (Spring Boot) | Render, as Docker web services | Free |
| Frontend (React) | Vercel | Free (Hobby) |

Total time is about 30–40 minutes. Most of it is Render building the backend the first time.
Do the steps **in this order**, because each step needs an address from the one before.

---

## 1. Push the code to GitHub

The repository is `https://github.com/Avi112005/resqnet`. In this folder:

```powershell
git add .
git commit -m "ResQNet: React frontend, Spring Boot backend, Flask AI service"
git push -u origin main
```

---

## 2. Supabase: create the database

1. Open [supabase.com](https://supabase.com), sign in, and choose **New project**:
   - **Name:** `resqnet`.
   - **Database password:** choose a strong one and **save it**. You need it in step 3.
   - **Region:** **South Asia (Mumbai)**.
2. When the project is ready, click **Connect** at the top of the page.
3. Choose the **Session pooler** connection, not "Direct connection". Render can't reach the direct one.

   You will see something like:
   ```
   host: aws-0-ap-south-1.pooler.supabase.com   port: 5432   database: postgres   user: postgres.abcdefghijklmnop
   ```
4. Write these three values down for step 3:

| Render setting | Value |
|---|---|
| `DB_URL` | `jdbc:postgresql://<host>:5432/postgres?sslmode=require`, for example `jdbc:postgresql://aws-0-ap-south-1.pooler.supabase.com:5432/postgres?sslmode=require` |
| `DB_USER` | the user shown, **including** the part after the dot, for example `postgres.abcdefghijklmnop` |
| `DB_PASSWORD` | the database password you chose |

You don't need to create any tables. The backend creates all of them on its first start and loads the sample data.

---

## 3. Render: the AI service and the backend

1. Open [render.com](https://render.com), sign in with GitHub, then choose **New → Blueprint**.
2. Pick the **`resqnet`** repository. Render reads `render.yaml` and shows two services: **resqnet-ai** and **resqnet-backend**.
3. Fill in the values it asks for:

| Setting | Value |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | from step 2 |
| `AI_URL` | `https://resqnet-ai.onrender.com` |
| `CORS_ORIGINS` | `https://resqnet.vercel.app` for now; you set the real address in step 5 |
| `ADMIN_PASSWORD` | a temporary password for `admin.vadodara`: **your own, at least 8 characters** (the backend refuses to start with the default `admin@123`). The app asks for a new one at first sign-in |

   These are set automatically:
   - `JWT_SECRET` and the AI service's `AI_SERVICE_TOKEN` are random secrets that Render generates; the backend receives the token from the AI service.
   - `REQUIRE_SECURE_CONFIG=true` makes both services refuse to start if a secret is missing or left at a development default.
   - `SEED_DEMO_DATA` is `true`.
4. Click **Apply**. The AI service builds in about 3 minutes and the backend in about 8–10 minutes.
5. When both show **Live**, open each service and check its address at the top:
   - **AI service:** if it isn't exactly `https://resqnet-ai.onrender.com`, go to **resqnet-backend → Environment**, set `AI_URL` to the real address, and click **Save**.
   - **Backend:** usually `https://resqnet-backend.onrender.com`. Check that `https://resqnet-backend.onrender.com/api/health` shows `{"status":"UP"}`.

---

## 4. Vercel: the frontend

1. Open [vercel.com](https://vercel.com), sign in with GitHub, then choose **Add New → Project** and import **`resqnet`**.
2. Set these:
   - **Root Directory:** `frontend`. Vercel then detects **Vite** by itself.
   - **Environment Variables:** add `VITE_API_URL` = your backend address from step 3, for example `https://resqnet-backend.onrender.com`, with **no slash at the end**.
3. Click **Deploy**. It takes about 1 minute.
4. Copy the production address Vercel gives you, for example `https://resqnet-xyz.vercel.app`.

---

## 5. Allow the frontend to call the backend

Go to **Render → resqnet-backend → Environment** and set `CORS_ORIGINS` to your Vercel address from step 4. Use the exact address, starting with `https://`, with no slash at the end. Click **Save**. The backend restarts in about a minute; your data stays in Supabase.

---

## 6. First sign-in

Open your Vercel address and sign in:
- **Administrator:** `admin.vadodara` with the `ADMIN_PASSWORD` from step 3. You'll be asked to choose your own password.
- **Field worker:** `field.vadodara` / `field@123`. This is a sample account.

---

## 7. Keep it awake during the demo

Render's free services go to sleep after 15 minutes without visitors, and waking up takes about a minute.
For the days you need it, set up a free monitor at [cron-job.org](https://cron-job.org) or [UptimeRobot](https://uptimerobot.com) to open both of these addresses **every 5 minutes**:

```
https://resqnet-backend.onrender.com/api/health
https://resqnet-ai.onrender.com/health
```

Two services running 24 hours a day use about 48 of Render's 750 free hours each day, so a few days is fine.

---

## Good to know

- **Retrained models are stored on the AI service's own disk.** Render's free plan wipes that disk whenever the service restarts or is deployed again. After you retrain on the Admin page, **don't redeploy the AI service**; otherwise only v1 (the report's model) comes back. Everything else (incidents, users, stock, verified priorities) is stored in Supabase and is never lost.
- Pushing to GitHub redeploys automatically: Render rebuilds the services and Vercel rebuilds the frontend.
- **When you're done**, go to Render → each service → **Settings → Suspend**, or delete them. In Supabase you can pause the project.

## If something doesn't work

| What you see | Fix |
|---|---|
| Backend log: `Connection refused` or a timeout to the database | `DB_URL` must use the **Session pooler** host (`…pooler.supabase.com`), not `db.<ref>.supabase.co` |
| Backend log: `password authentication failed` | `DB_USER` must include the project part, e.g. `postgres.abcdefghijklmnop`; check `DB_PASSWORD` |
| Frontend: "Cannot reach the server at …" | `VITE_API_URL` is wrong, or the backend is still waking up. After changing it in Vercel, click **Redeploy** |
| Browser console: a `CORS` error | `CORS_ORIGINS` on Render must exactly match the Vercel address (https, no trailing slash) |
| Top bar shows **AI OFFLINE** | `AI_URL` on the backend is wrong, or the AI service is asleep. Open its `/health` address once |
| Backend log: `Insecure configuration (REQUIRE_SECURE_CONFIG=true)` | The message lists what is missing; usually `ADMIN_PASSWORD` is still `admin@123` or `CORS_ORIGINS` is not your Vercel address |
| Backend log: AI service `401 Unauthorized` | `AI_SERVICE_TOKEN` differs between the two services. Check that it comes from the AI service (`render.yaml` does this) |
| Page shows 404 after refreshing | `frontend/vercel.json` must be in the repository (it is), and the Root Directory must be `frontend` |
