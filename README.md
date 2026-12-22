# Twitter Clone Backend & Frontend

![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.0.6-6DB33F?logo=springboot&logoColor=white)
![Spring Modulith](https://img.shields.io/badge/Spring_Modulith-Modular_Monolith-success)
![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
![TypeScript](https://img.shields.io/badge/TypeScript-5-3178C6?logo=typescript&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-8-4479A1?logo=mysql&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/NeonDB-PostgreSQL-336791?logo=postgresql&logoColor=white)
![Session_Authentication](https://img.shields.io/badge/Auth-Session_Based-blue)
![License](https://img.shields.io/badge/License-MIT-green)

> **Status:** This project is based on a [previous microservice based project](https://github.com/shawshank725/twitter-clone-spring-boot-react-microservices). This project just introduces modulith architecture and fixes existing issues and can be deployed easily.

This is a **modulith-architecture based Twitter clone** built with **Spring Boot**, **Java 17**, **React.js**, and a relational database.
It supports real-time interactions using **WebSockets** (for notifications), image cropping, and a paginated timeline system.
Database scripts are provided for both **MySQL** (`sql-scripts/mysql/`) and **NeonDB / PostgreSQL** (`sql-scripts/neon/`).

For detailed documentation see:
- [`docs/PROJECT_OVERVIEW.md`](./docs/PROJECT_OVERVIEW.md)
- [`docs/ARCHITECTURE.md`](./docs/ARCHITECTURE.md)
- [`docs/AUDIT_REPORT.md`](./docs/AUDIT_REPORT.md)

## Recent Changes

- Removed the unused OpenFeign reference from the README. The backend does not use OpenFeign.
- Split database scripts into `sql-scripts/mysql/` and `sql-scripts/neon/` because MySQL and PostgreSQL syntax differ.
- Fixed notification pruning:
  - **MySQL**: MySQL triggers cannot modify the table that fired them. Replaced the broken trigger with a stored procedure (`prune_notifications`) and an hourly `prune_notifications_event`, keeping all UNREAD notifications and at most 20 READ notifications per user. The MySQL Event Scheduler must be enabled (`SET GLOBAL event_scheduler = ON;`).
  - **NeonDB / PostgreSQL**: implemented the pruning logic as a working `AFTER INSERT` trigger using `notification_time` (the previous script referenced a non-existent `created_at` column).
- Relicensed under the MIT License and added the [`LICENSE`](./LICENSE) file. The README badge and license section now agree.
- Replaced all Java `System.out.println` diagnostics with SLF4J logging, deleted unused `NewPostEntity`, and removed unused frontend hook/dependencies.
- Fixed the frontend **WebSocket reload race**:
  - **Problem:** reloading while logged in could throw `InvalidStateError: Failed to execute 'send' on 'WebSocket': Still in CONNECTING state`. React StrictMode ran the `App.tsx` effect twice: cleanup called STOMP `disconnect()` while the old socket was still connecting, and a stale connect callback could subscribe using the newer socket before it opened.
  - **Fix:** `SocketClient.tsx` now closes connecting raw sockets safely without sending a frame, ignores callbacks from stale clients, and subscribes only when the client is connected and the WebSocket is `OPEN`. `App.tsx` passes the connected client to `subscribeToNotifications`.
- User endpoints (`/user/getUserByUserId`, `/user/updateUserProfile`) now return `UserDTO` instead of the raw `User` entity; `User.password` is `@JsonIgnore`; removed `password` and `role` from frontend `User` type.
- Account deletion now removes follow relationships in both directions with one transactional bulk delete; `connections` has cascade foreign keys to `users` and a `followee_id` index in the MySQL and Neon scripts. Posts and media from deleted accounts remain, as intended.
- Account deletion is a single transactional operation. `POST /user/deleteAccount` accepts a JSON body `{ "password": "..." }`; the account is derived from the authenticated session (never from a client-supplied username or user ID). On success, the user's likes, bookmarks, connections, role links, and user row are removed, the HTTP session is invalidated, and posts/replies/quotes/media are preserved. The old `POST /post/deletePostsOfUser` endpoint was removed. Notifications are not deleted and may still reference the deleted user ID (existing behavior, left unchanged).
- Fixed real-time notification delivery (C-11): the WebSocket handshake principal now uses the user's immutable numeric `userId` instead of the username, and the frontend subscribes to canonical `/user/notification`. Server sends to `String.valueOf(notifiedUserId)` now match the connected principal.
- Fixed follow suggestions: `getUserFollowees` now reads users the given user follows (`findAllByFollowerId`, mapping `followeeId`) instead of followers; `TimelineService#getFollowees` uses it, so `generateFollowSuggestions` excludes users already followed rather than followers.

## Demo Video
![hippo](./output/demo-twitter.gif)


## Table of Contents

- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Architecture Comparison](#architecture-comparison)
- [Prerequisites](#prerequisites)
- [Installation & Setup](#1-fork-or-clone-the-repository)
  - [Clone Repository](#1-fork-or-clone-the-repository)
  - [Database Setup](#2-set-up-the-database)
  - [Frontend Setup](#3-set-up-the-frontend)
  - [Backend Setup](#4-set-up-the-backend)
  - [Run Backend](#5-run-the-backend)
  - [Run Frontend](#6-run-the-frontend)
  - [Register an Account](#7-register-an-account)
- [System design & Flows](#system-design--flows)
  - [Timeline Generation](#-timeline-generation)
  - [Suggested People to Follow](#-suggested-people-to-follow)
  - [Settings Page Includes](#-settings-page-includes)
- [Added Features & Fixes](#added-features--fixes)
- [Screenshots](#screenshots)
- [License](#license)
- [Author](#author)

---

## Tech Stack
- **Backend**: Spring Boot 4.0.6 (Java 17), WebSockets, Spring Modulith, Session Based authentication
- **Frontend**: React, Vite, TanStack Query, React Easy Crop
- **Database**: MySQL 8 by default; NeonDB (PostgreSQL) supported through the SQL scripts in `sql-scripts/neon/`
- **Media**: Cloudinary
- **GIFs**: Giphy (frontend)

---

## Project Structure
```text
Backend
├── Authentication Module
├── Posting Module
│   ├── Posts
│   ├── Likes
│   └── Bookmarks
├── Connection Module
├── Notification Module
├── Timeline Module
├── Media Module
└── Orchestration Module

Frontend

Database scripts
├── sql-scripts/mysql/   # MySQL 8 scripts
└── sql-scripts/neon/    # NeonDB / PostgreSQL scripts
```

---

<h2 id="architecture-comparison">Architecture Comparison</h2>

<table>
  <thead>
    <tr>
      <th>Metric</th>
      <th>Microservices Version</th>
      <th>Modulith Version</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td>Number of Services</td>
      <td>8</td>
      <td>1</td>
    </tr>
    <tr>
      <td>Source Files</td>
      <td>256</td>
      <td>204</td>
    </tr>
    <tr>
      <td>Lines of Code</td>
      <td>15,556</td>
      <td>14,693</td>
    </tr>
    <tr>
      <td>Inter-Service Communication</td>
      <td>REST API Calls</td>
      <td>In-Process Calls</td>
    </tr>
    <tr>
      <td>API Calls Between Components</td>
      <td>Higher</td>
      <td>Lower</td>
    </tr>
    <tr>
      <td>Deployment Units</td>
      <td>8 Services</td>
      <td>1 Application</td>
    </tr>
    <tr>
      <td>Operational Complexity</td>
      <td>Higher</td>
      <td>Lower</td>
    </tr>
    <tr>
      <td>Local Development Setup</td>
      <td>More Complex</td>
      <td>Simpler</td>
    </tr>
    <tr>
      <td>Debugging</td>
      <td>Distributed</td>
      <td>Centralized</td>
    </tr>
  </tbody>
</table>

---

## Prerequisites

- Java 17
- Node.js
- MySQL Server (default setup) **or** a PostgreSQL / NeonDB database
- MySQL Workbench or `psql` / Neon SQL Editor
- Cloudinary Account
- Giphy API Key

---


### 1. Fork or Clone the Repository

```bash
git clone https://github.com/shawshank725/twitter
cd twitter
```

### 2. Set Up the Database

The repository contains separate scripts because MySQL and PostgreSQL syntax differ.

#### Option A: MySQL (default `application.properties` configuration)

1. Install MySQL Server and MySQL Workbench.
2. Execute the scripts in `sql-scripts/mysql/` one by one in this order, or run `sql-scripts/mysql/combined.sql`:
   - `create and use twitter database.sql`
   - `create-authentication-table.sql`
   - `create-posting-database-table.sql`
   - `create-likes-table.sql`
   - `create-bookmarks-table.sql`
   - `create-follower-followee-table.sql`
   - `create-notifications-table.sql`
   - `create-notification-pruning.sql`
3. The default application configuration uses database `twitter` at `jdbc:mysql://localhost:3306/twitter` with username `root` and password `root`. Update `backend/src/main/resources/application.properties` if your credentials differ.
4. Enable the MySQL Event Scheduler so notifications are pruned by `prune_notifications_event`:
   ```sql
   SET GLOBAL event_scheduler = ON;
   ```
   (or start `mysqld` with `--event-scheduler=ON`). The procedure can also be run manually with `CALL prune_notifications();`.

#### Option B: NeonDB / PostgreSQL

1. Create a Neon project and a database named `twitter` (or run `sql-scripts/neon/create-database.sql` while connected to an existing database, then reconnect to `twitter`).
2. Run the scripts in `sql-scripts/neon/` against that database one by one, or run `sql-scripts/neon/combined.sql`:
   - `create-authentication-table.sql`
   - `create-posting-database-table.sql`
   - `create-likes-table.sql`
   - `create-bookmarks-table.sql`
   - `create-follower-followee-table.sql`
   - `create-notifications-table.sql`
   - `create-notification-pruning-trigger.sql`
3. The backend's `application.properties` currently has MySQL configured as the active datasource. To use NeonDB/PostgreSQL, enable the PostgreSQL JDBC driver in `backend/pom.xml` (the `org.postgresql:postgresql` dependency is present but commented out) and point `spring.datasource.url`, `username`, and `password` to your Neon connection string (for example via `NEON_DATABASE_CONNECTION_STRING`). No Java source changes are required for the schema difference.

### 3. Set Up the Frontend

Open the `frontend` folder in VS Code (or any preferred code editor).

Install dependencies:

```bash
npm install
```

Create a `.env` file inside the `frontend` directory:

```env
VITE_GIPHY_API=your_giphy_api_key
VITE_SPRING_BOOT_APP=http://localhost:8080
```
You can either use it locally and set this as localhost OR you can deploy the backend on render or any other service and paste the URL here.

### 4. Set Up the Backend

Open the `backend` folder in IntelliJ IDEA (recommended) or another Java IDE.

Import the project and allow Maven to download all dependencies.

Create a `.env` file in the root of the `backend` directory:

```env
REACT_WEBSITE_URL=http://localhost:5173
CLOUDINARY_CLOUD_NAME=your_cloud_name
CLOUDINARY_API_KEY=your_api_key
CLOUDINARY_API_SECRET=your_api_secret
```

`REACT_WEBSITE_URL` is required (used by CORS and the WebSocket allowed origin). Its value must match the URL where the frontend runs.

Open `application.properties` and configure your database credentials:

```properties
spring.datasource.username=your_username
spring.datasource.password=your_password
spring.datasource.url=jdbc:mysql://localhost:3306/twitter
```

For NeonDB/PostgreSQL, update the datasource URL/credentials and enable the PostgreSQL driver as described in Option B above.

### 5. Run the Backend

Start the Spring Boot application from your IDE, or run:

```bash
cd backend
./mvnw spring-boot:run
```

On Windows use `mvnw.cmd spring-boot:run`.

### 6. Run the Frontend

From the `frontend` directory:

```bash
npm run dev
```

### 7. Register an Account

Open:

```text
http://localhost:5173/auth
```

Create an account and start using the application.

---

## System design & Flows

### 🔹 Timeline Generation
1. Posts are delivered to the frontend newest-first through page/size pagination (`GET /timeline/generate`).
2. Infinite scrolling is added to the frontend.

### 🔹 Suggested People to Follow
1. The suggestions endpoint returns up to 4 suggested user IDs per request.
2. The endpoint excludes the current user and users they already follow, then picks up to 4 random candidates.

### 🔹 Settings Page Includes
- Change username
- Change password
- Delete account

🔹 **Change Username**
- Check backend if new username is already taken.
- Show green tick if available, red cross if not.
- Backend endpoint validates & updates.

---

## Added Features & Fixes
1. User authentication, logout, account deletion, and password validation
2. Create, reply to, delete, like, bookmark, and quote-retweet posts
3. Paginated timeline, profile posts, bookmarks, and likes views
4. Follow / unfollow system
5. Notification system for likes, follows, replies, quote retweets, and mentions
6. User profile management with profile editing, photo cropping, profile/background photo removal, joined date display, and username validation
7. Advanced post viewing with parent post navigation, post modal, clickable posts, quote-retweet viewer, and custom photo viewer
8. Search functionality
9. Settings page
10. Tab-based navigation and improved profile layout
11. Rich post formatting and improved date formatting
12. Enhanced user experience through empty-state messages, UI fixes, sidebar improvements, and project restructuring
13. Separate MySQL and NeonDB/PostgreSQL SQL script folders and fixed notification pruning scripts
14. MIT License added

---
## Screenshots

<h3>Home Page & Profile Page</h3>

<p>
  <img src="./output/home%20page.png" width="49%">
  <img src="./output/responsive%20profile%20page.png" width="49%">
</p>

<h3>Settings & Likes</h3>

<p>
  <img src="./output/settings.png" width="49%">
  <img src="./output/likes%20tab.png" width="49%">
</p>

<h3>Notifications</h3>

<p>
  <img src="./output/follow%20notifications.png" width="49%">
  <img src="./output/mention%20notifications.png" width="49%">
</p>

---

## License

This project is licensed under the **MIT License**.
See [LICENSE](./LICENSE) for details.

---

## Author
**Shashank Verma**
Creator of this Twitter Clone Project.
