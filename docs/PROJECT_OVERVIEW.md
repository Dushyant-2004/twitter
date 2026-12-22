# Project Overview

This document is the entry point for developers and AI agents working on this repository. It describes the system as it is currently implemented in source code. Where the README or other top-level comments disagree with the code, the code is treated as authoritative and the discrepancy is listed in [README inconsistencies](#readme-inconsistencies).

Some items in this repository could not be verified without running the application against a live MySQL database (schema scripts must be executed manually and some contain defects). Those items are marked **Unverified**.

## 1. What the application does

A Twitter/X-like social media application delivered as:

- A **Spring Boot modular monolith** (`backend/`) using Spring Modulith and Spring Data JPA.
- A **React + TypeScript SPA** (`frontend/`) built with Vite and TanStack Query.
- A **MySQL relational database** whose schema is created by SQL scripts in `sql-scripts/` (Hibernate does not create or migrate the schema).

Verified functional areas:

- User registration, login, logout, session restoration, profile editing (name, bio, website, location, profile/background photo), username change, password change, and account deletion.
- Posts with text (up to 300 characters), optional media (up to 4 attachments enforced by the frontend), replies, and quote retweets.
- Likes and bookmarks (publicly visible to any authenticated user, despite README wording).
- Follow / unfollow relationships and follower/followee listing.
- Notifications for like, reply, quote, mention, and follow events, persisted in the database and pushed over STOMP-over-WebSocket.
- A global, newest-first paginated timeline with infinite scroll.
- Search by username/name and post text.
- Media upload to Cloudinary.
- Optional Giphy search/attachment support in the frontend.

Not implemented (or only partially wired):

- Personalized timeline filtering (the timeline returns all posts globally).
- Retweet support (the `PostTypeEnum` has `RETWEET`, but the SQL schema enum and frontend do not use it).
- Blocked users (a `blocked_users` table exists in `sql-scripts/create-follower-followee-table.sql`, but there is no entity, service, or endpoint for it).
- Post visibility enforcement (`PRIVATE` and `FOLLOWERS` values exist in the model; no query filters by visibility).
- OpenAPI/Swagger usage in the frontend (springdoc is on the classpath; no code or docs depend on it).

## 2. Technology stack

### Backend (`backend/pom.xml`)

| Component | Version / notes |
|---|---|
| Java | 17 (`<java.version>17</java.version>`, Dockerfile uses `eclipse-temurin:17-*`) |
| Spring Boot | 4.0.6 (parent POM); starters: webmvc, data-jpa, security, validation, websocket, actuator |
| Spring Modulith | 2.0.6 (`starter-core`, `starter-jpa`, `actuator`, `observability`, `starter-test`) |
| Database | MySQL via `mysql-connector-j` (runtime); PostgreSQL dependency is commented out |
| Cloudinary | `com.cloudinary:cloudinary-http45:1.39.0` |
| Spring Security Messaging | `spring-security-messaging` (present; no WebSocket message security configured) |
| API docs | `springdoc-openapi-starter-webmvc-ui:3.0.2` (on classpath, unused by app code) |
| Build | Maven with wrapper (`mvnw`, `mvnw.cmd`) |
| Other | Lombok; Spring Boot devtools (runtime, optional) |

### Frontend (`frontend/package.json`)

| Component | Version / notes |
|---|---|
| React | ^19.1.0 |
| TypeScript | ~5.8.3 (`strict`, `noUnusedLocals`, `noUnusedParameters`) |
| Vite | ^7.0.6 (`@vitejs/plugin-react` ^4.6.0) |
| Routing | `react-router-dom` ^7.6.3 |
| Server state | `@tanstack/react-query` ^5.83.0 (+ devtools) |
| HTTP | `axios` ^1.10.0, all calls use `withCredentials: true` |
| WebSocket | `stompjs` ^2.3.3 over native `WebSocket` |
| UI / rich content | MUI, `lucide-react`, `@heroicons/react`, `react-toastify`, `emoji-picker-react`, `quill`, `react-easy-crop`, `@giphy/*`, `date-fns`, `dayjs`, `moment` |

### Database

- **MySQL only** in the current working tree. `application.properties` has `spring.datasource.url = jdbc:mysql://localhost:3306/twitter`, username `root`, password `root`. A Neon/PostgreSQL URL is present only as a comment.
- No `spring.jpa.hibernate.ddl-auto` setting is present. Schema DDL must come from `sql-scripts/`.
- `spring.jpa.properties.hibernate.jdbc.time_zone=UTC`.
- SQL scripts are written with MySQL syntax (`ENGINE=InnoDB`, `ENUM`, `DELIMITER`, MySQL triggers).

## 3. Major application features (verified)

| Feature | Backend implementation | Frontend implementation |
|---|---|---|
| Registration | `AuthController#register` (`POST /auth/register`) validates uniqueness/password via `validateAccount`, then `UserService#addUser` | `RegisterPage` calls availability endpoints and `handleRegister` |
| Login / session | `AuthController#login` authenticates with `AuthenticationManager` and stores `SecurityContext` in `HttpSession` | `LoginPage` posts credentials, then fetches `/user/{username}` and stores user in `AuthContext` |
| Session restore / logout | `GET /user/me` reads authenticated principal; Spring Security logout at `/auth/logout` invalidates session and deletes `JSESSIONID` | `AuthContext#restoreSession`; `Sidebar` calls `handleLogout` |
| Profile | `UserController` endpoints; `UserServiceImpl#updateUser(UpdatedUser)` | `ProfilePage`, `EditProfileModal`, `ImageCropper`, `PhotoViewer` |
| Settings | `updateUsername`, `changePassword`, `deleteAccount` in `UserController` | `SettingsPage` and `pages/settings/*` |
| Posts | `PostController` (`/post`), `PostServiceImpl`, `PostRepository`, `PostMediaRepository` | `PostingArea`, `PostModal`, `PostCard`, `PostTextBar`, `PostMediaDisplayer` |
| Replies / quote retweets | Same post table via `replyToPostId` / `quotedPostId`; `QuoteRetweetController` (`/quote`) provides quote counts/posts | `PostViewerPage`, `QuoteRetweetPage`, `QuotedPostCard` |
| Likes | `LikeController` (`/like`), `LikeServiceImpl` | `LikeQueries`, `LikeService`; `PostCard` |
| Bookmarks | `BookmarkController` (`/bookmark`), `BookmarkServiceImpl` | `BookmarksPage`, `BookmarksQueries`, `PostCard` |
| Follow / unfollow | `ConnectionController` (`/connection`), `ConnectionServiceImpl` | `FollowingMethods`, `ProfilePage`, `ConnectionPage`, follow suggestions in `Layout` |
| Notifications | `NotificationController` (`/notifications`), `NotificationServiceImpl`, `WebSocketConfig` | `NotificationPage`, `SocketClient`, `NotificationItem`, `Sidebar` unread count |
| Timeline / pagination | `POST`-free `GET /timeline/generate` in `TimelineController` → `PostService#getPostsForTimeline` | `useGetTimeline` infinite query, IntersectionObserver sentinel in `HomePage` |
| Search | `GET /timeline/getSearchResult` combining user and post ID searches | `SearchPage`, `SearchField` |
| Media | `MediaController` (`/media/uploadMedia`, `/media/deleteMedia`), Cloudinary config/service | `MediaService.ts`, Giphy dialogs, emoji dialog |
| Real-time notifications | STOMP broker in `WebSocketConfig`; handshake principal name is numeric `userId`; server sends to `/user/{userId}/notification` | `SocketClient.tsx` connects on login, subscribes to canonical `/user/notification`, shows toasts + invalidates queries |

## 4. Backend architecture overview

Base package: `com.social.twitter`. Spring Modulith detects these modules (each direct subpackage of the base package):

| Module | Package | Public API (root interfaces) | Responsibility |
|---|---|---|---|
| authentication | `authentication` | `UserService`, `RoleService` | Users, roles, BCrypt hashing, login/register/logout endpoints, profile/settings endpoints, Spring Security config |
| connections | `connections` | `ConnectionService` | Follower/followee relationships and follow notifications |
| media | `media` | `MediaService` | Cloudinary upload/delete |
| notification | `notification` | `NotificationService` | Persist notifications and push STOMP messages; notifications REST endpoints |
| orchestration | `orchestration` | `OrchestrationService` | Cross-module account-deletion cleanup |
| posting | `posting` (nested `posts`, `likes`, `bookmarks`) | `PostService`, `PostMediaService`, `LikeService`, `BookmarkService` | Posts, quote retweets, replies, likes, bookmarks |
| timeline | `timeline` | none (controller/service only) | Global timeline page, follow suggestions, combined search result |

Important details:

- Spring Modulith is primarily used for **package structure and documentation/verification**; `application.properties` does not enable JDBC event publication, and there are no `@ApplicationModuleListener` or `@DomainEvents` usages. Cross-module calls are direct Java calls through the public interfaces listed above.
- `package-info.java` files add named interfaces: `posting.posts` → `@NamedInterface("posts")`, `posting.posts.dto` → `@NamedInterface("dto")`, `posting.likes` → `@NamedInterface("likes")`, `posting.bookmarks` → `@NamedInterface("bookmarks")`. `timeline/package-info.java` declares `@ApplicationModule(allowedDependencies = {"posting::posts", "authentication", "connections", "posting::dto"})`.
- Several public interfaces and DTOs expose internal JPA entities (for example `PostService` returns `PostEntity`, `NotificationService` uses `NotificationEntity`, `UserService` uses `User`). This leaks module internals despite the `internal` package convention; see `AUDIT_REPORT.md`.
- Tests: `ModularityTest.java` (class `ModularityTests`) runs `ApplicationModules.of(TwitterApplication.class).verify()`. `TwitterApplicationTests` runs `contextLoads()` with `@SpringBootTest`. No other backend or frontend tests exist. Whether the modularity verification passes is **Unverified** here (it was not executed); static inspection shows violations (internal cross-module imports and an authentication ↔ orchestration cycle).

## 5. Frontend architecture overview

- Entry: `frontend/src/main.tsx` creates a `QueryClient`, wraps app in `QueryClientProvider`, `BrowserRouter`, `AuthProvider`, `ToastContainer`; exports `queryClient` for non-hook invalidation.
- Routing: `frontend/src/App.tsx` defines public routes (`/auth`, `/login`, `/register` wrapped by `PublicRoute`) and protected routes under `/` with `Layout` (`/home`, `/settings/*`, `/:username`, `/:username/:connectionType`, `/post/:postId`, `/post/:postId/quotePosts`, `/bookmarks`, `/notifications`, `/search`). `/` redirects to `/home`.
- `ProtectedRoute` redirects unauthenticated users to `/auth`; `PublicRoute` redirects authenticated users to `/home`. Both rely on `AuthContext`.
- `AuthContext` restores the session by calling `GET /user/me` with cookies on mount, then exposes `{ session: { user, isLoggedIn }, setSession, isLoading, setIsLoading }`.
- Server state: TanStack Query hooks in `src/api/query/*`; API wrappers in `src/api/service/*`; all use `axios` with `withCredentials: true` and base URL `SPRING_BOOT_LOCALHOST = import.meta.env.VITE_SPRING_BOOT_APP`.
- Real-time: `App.tsx` opens the socket when `session.user` exists via `connectSocket` from `src/socket/SocketClient.tsx`. The client uses native `WebSocket` to `${ws(s)://<backend>}/ws` + `Stomp.over`, subscribes to canonical `/user/notification`, shows toasts, and invalidates React Query keys `["user-notifications", userId]`.
- Sessions are cookie-based (`JSESSIONID`), not JWT. There is no axios interceptor for authentication or 401 handling.
- Path aliases: `@`, `@api`, `@assets`, `@components`, `@constants`, `@context`, `@hooks`, `@methods`, `@pages`, `@socket`, `@styles`, `@types` (defined in `vite.config.ts` and `tsconfig.app.json`).
- Build: `npm run build` runs `tsc -b && vite build`; lint via `eslint .`. No frontend test script or test library exists.

## 6. Project directory structure

```text
twitter using modulith/
├── README.md                       # Existing project README (contains inconsistencies; see below)
├── backend/
│   ├── pom.xml                     # Maven build (Spring Boot 4.0.6, Java 17, Modulith 2.0.6)
│   ├── mvnw, mvnw.cmd, .mvn/       # Maven wrapper
│   ├── Dockerfile                  # Multi-stage temurin 17 build/run image
│   ├── compose.yaml                # MySQL-only compose file (database name/credentials differ from app config)
│   ├── src/main/java/com/social/twitter/
│   │   ├── TwitterApplication.java # @SpringBootApplication entry point
│   │   ├── authentication/         # UserService/RoleService + internal (config, controller, dto, entity, repository, service)
│   │   ├── connections/            # ConnectionService + internal (controller, dto, entity, repository, service)
│   │   ├── media/                  # MediaService + internal (config, controller, service)
│   │   ├── notification/           # NotificationService + internal (controller, entity, enums, repository, service, websocket)
│   │   ├── orchestration/          # OrchestrationService + service/OrchestrationServiceImpl
│   │   ├── posting/
│   │   │   ├── posts/              # PostService, PostMediaService, dto/, internal/(controller, entity, enums, repository, service)
│   │   │   ├── likes/              # LikeService, package-info, internal/(controller, entity, repository, service)
│   │   │   └── bookmarks/          # BookmarkService, package-info, internal/(controller, entity, repository, service)
│   │   └── timeline/               # package-info, internal/(controller, entity/SearchResult, service)
│   ├── src/main/resources/
│   │   ├── application.properties  # DB, env-var placeholders, multipart limits, session cookie, logging
│   │   └── static/images/          # default profile/background images
│   └── src/test/java/com/social/twitter/
│       ├── ModularityTest.java     # Modulith ApplicationModules.verify()
│       └── TwitterApplicationTests.java # @SpringBootTest context load
├── frontend/
│   ├── package.json, package-lock.json, vite.config.ts, tsconfig*.json, eslint.config.js, index.html
│   ├── public/_redirects           # Netlify SPA fallback
│   └── src/
│       ├── App.tsx, main.tsx
│       ├── api/service/            # axios wrappers per backend domain
│       ├── api/query/              # TanStack Query hooks
│       ├── components/             # UI components (posts/, connections/, dialogs, etc.)
│       ├── constants/              # backend base URL, Giphy key, photo URLs, limits
│       ├── context/AuthContext.tsx
│       ├── hooks/useOutsideAlerter.ts
│       ├── methods/                # follow helpers, text/mention parsing, post helpers
│       ├── pages/                  # route pages + settings/ + ProtectedRoute/PublicRoute/Layout
│       ├── socket/SocketClient.tsx # STOMP client and notification subscription
│       ├── styles/                 # component/page CSS
│       ├── types/                  # TypeScript entity/DTO types
│       └── assets/                 # icons/images
├── sql-scripts/                    # Manual MySQL schema creation scripts (see below)
└── output/                         # Screenshots, GIF, demo MP4 used by README
```

Root-level `docker build twitter.txt` is a plain text note with `docker build`/`tag`/`push` commands targeting `shashankverma725/twitter-backend`.

## 7. Responsibilities of each major module

### authentication
- `SecurityConfig`: BCrypt encoder, `DaoAuthenticationProvider` with `CustomUserDetailsService`, CORS for one origin (`twitter.frontend-url`), CSRF disabled, session policy `IF_REQUIRED`, logout at `/auth/logout`, permits `OPTIONS /**`, `GET /misc`, `POST /auth/register`, `POST /auth/login`, `GET /user/emailAvailable`, `GET /user/usernameAvailable`; all other requests authenticated.
- `AuthController` (`/auth`): `register`, `login`, `validate`, password policy check (`validatePassword`).
- `UserController` (`/user`): `me`, profile lookup by `{username}`, availability checks, `getUserIdByUsername`, `updateUserProfile`, `getUserByUserId`, `updateUsername`, `changePassword`, `deleteAccount`. `POST /user/deleteAccount` accepts JSON `{ "password": "..." }` (`DeleteAccountRequest`), resolves the account only from the authenticated principal (`AuthenticatedUser#getUserId()`), verifies the password before any mutation, calls `UserService#deleteUserAccount`, and invalidates the HTTP session only after success.
- `UserServiceImpl`: CRUD, default role `ROLE_USER`, suggestions via loading all users and shuffling, search by username/name; transactional `deleteUserAccount(userId)` runs cleanup orchestration, removes `users_roles` links via `UserRepository#deleteUserRolesByUserId`, then deletes the user.
- `CustomUserDetailsService` loads `User` by username and wraps it in `UserPrincipal` (authorities hardcoded to `ROLE_USER` in `UserPrincipal`).
- Entities: `User` (`users` table, EAGER `@OneToOne` to `Role` via `users_roles`), `Role` (`roles`), `UserDTO`, `UpdatedUser`, `UserToDtoMapper`, `RegistrationRequest`, `LoginRequest`.
- `MiscController` exposes `GET /misc` returning `OK`.

### connections
- `ConnectionController` (`/connection`): add, delete by id/entity/follower+followee, `getUserConnections` (returns `FollowerFolloweeDTO`), `getUserConnectionsList` (followees plus self).
- `ConnectionServiceImpl`: saves connections and triggers `NotificationService#createFollowNotification`; getters for followers/followees.
- Entity `ConnectionEntity` (`connections`: `connection_id`, `follower_id`, `followee_id`).
- `getUserFollowees` reads `findAllByFollowerId` and maps `followeeId`; `getUserFollowers` reads `findAllByFolloweeId` and maps `followerId`. `deleteAllConnectionsByUserId` deletes both follower and followee rows in one transaction.

### media
- `CloudinaryConfig` builds a `Cloudinary` bean from `cloudinary.cloud_name`, `cloudinary.api_key`, `cloudinary.api_secret`.
- `MediaController` (`/media`): `uploadMedia` (multipart `media`), `deleteMedia` (`@RequestParam imageUrl`).
- `MediaServiceImpl`: uploads bytes with `resource_type: auto`, random UUID `public_id`, returns Cloudinary `url`; extracts public ID from `/upload/` URL and destroys asset. No MIME/type/size validation in code beyond servlet multipart limits.

### posting
- `posting.posts`:
  - `PostController` (`/post`): `addPost` (`@Valid PostEntity`), `addMedia` (`NewPostMediaEntity` wrapper), `getUsersPosts`, `deletePost`, `getPostByPostId`, `getRepliesToPost`, `getPostIDs`, `getPostResults`. (The insecure `deletePostsOfUser` endpoint was removed; account deletion preserves posts, replies, quote posts, and media.)
  - `QuoteRetweetController` (`/quote`): `getQuotedCount`, `getQuotedPosts`.
  - `PostServiceImpl`: saves post and creates mention/quote/reply notifications; post queries; deletes Cloudinary media for URLs containing `res.cloudinary` then media rows and post; timeline page uses `PageRequest` sorted by `createdAt desc` and maps via `PostMapper`.
  - Entities: `PostEntity` (`posts`), `PostMediaEntity` (`post_media`), `NewPostMediaEntity` (used by `/post/addMedia`), enums `PostTypeEnum` (`ORIGINAL`, `REPLY`, `RETWEET`, `QUOTE`), `PostVisibilityEnum` (`PUBLIC`, `PRIVATE`, `FOLLOWERS`), `PostMediaEnum` (`IMAGE`, `VIDEO`, `GIF`).
  - DTOs: `PostDTO`, `PostMediaDTO`, `PostMapper`.
- `posting.likes`:
  - `LikeController` (`/like`): add, get by id, list by post, liked posts by user, likes count, delete by post+user, likes by user.
  - `LikeServiceImpl`: saves like and creates like notification when liker differs from post author; post lookups and bulk delete.
  - `LikeEntity` (`likes`, unique `(liked_by_user_id, liked_post_id)`).
- `posting.bookmarks`:
  - `BookmarkController` (`/bookmark`): add, list by user, remove by user+post, count by post, posts from bookmarks.
  - `BookmarkServiceImpl`: CRUD helpers and bulk delete.
  - `BookmarkEntity` (`bookmarks`, unique `(bookmarked_by_user_id, bookmarked_post_id)`).

### notification
- `NotificationController` (`/notifications`): `sendNotification`, `getAllNotificationsByUser`, `getUnreadNotificationsCount`, `markNotificationAsRead`, `deleteNotification`.
- `NotificationServiceImpl`: builds notification entities, persists them, sends via `SimpMessagingTemplate.convertAndSendToUser(String.valueOf(notifiedUserId), "/notification", saved)`, provides typed factory methods for mention/quote/like/reply/follow notifications and bulk delete.
- `NotificationEntity` (`notifications`, enums stored as strings, `notification_time` timestamp), `NotificationRepository`.
- `WebSocketConfig`: STOMP endpoint `/ws` (SockJS commented out), custom `UserIdHandshakeHandler` exposes the authenticated user's numeric `userId` as handshake principal name, simple broker `/user`, app prefix `/app`, user destination prefix `/user`, JSON message converter, principal argument resolver, allowed origin `twitter.frontend-url`.

### timeline
- `TimelineController` (`/timeline`): `generate` delegates to `PostService#getPostsForTimeline(page, size)`; `generateFollowSuggestions` calls `TimelineService#getFollowees` and passes the result to `UserService#getSuggestionsForFollowers`; `getSearchResult` returns `SearchResult(userIds, postIds)`.
- `TimelineService`: `getFollowees` delegates to `ConnectionService#getUserFollowees`.
- `SearchResult` record/class under `timeline.internal.entity`.

### orchestration
- `OrchestrationService#deleteUserAccountAndLikesAndConnections(userId)` is `@Transactional` and calls `LikeService#deleteAllLikesByUserId`, `BookmarkService#deleteAllBookmarksByUserId`, and `ConnectionService#deleteAllConnectionsByUserId`. It is invoked by `UserServiceImpl#deleteUserAccount` inside the same transaction as role-link removal and user deletion. Like and bookmark cleanup use bulk `@Modifying` JPQL deletes and propagate failures so the transaction rolls back.

## 8. External services and integrations

| Service | Usage | Configuration / env var |
|---|---|---|
| MySQL | Primary relational database | `spring.datasource.*` in `application.properties` (currently hardcoded localhost `twitter`, root/root) |
| Cloudinary | Media upload and deletion | `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` via `cloudinary.*` properties |
| Giphy | GIF search/picker in frontend | `VITE_GIPHY_API` |
| Backend HTTP + WebSocket | Frontend consumes REST and `/ws` STOMP endpoint | `REACT_WEBSITE_URL` (backend CORS + WS allowed origin), `VITE_SPRING_BOOT_APP` (frontend base URL) |

No message broker (Kafka/RabbitMQ), Redis, email, or Feign clients are present. Despite `spring.security.messaging` dependency, no WebSocket inbound channel security is configured.

## 9. Database technology and configuration

- MySQL 8-compatible DDL scripts under `sql-scripts/`:
  - `create and use twitter database.sql`
  - `create-authentication-table.sql` (`users`, `roles`, `users_roles`, seed roles `ROLE_USER`, `ROLE_ADMIN`)
  - `create-posting-database-table.sql` (`posts` with self-FK on quoted/reply and `post_type` ENUM missing `RETWEET`; `post_media`)
  - `create-likes-table.sql` (`likes`)
  - `create-bookmarks-table.sql` (`bookmarks`, no foreign keys)
  - `create-follower-followee-table.sql` (`connections` with CASCADE FKs to `users` and `followee_id` index; `blocked_users` unused by app)
  - `create-notifications-table.sql` (`notifications`)
  - `make-notification-deleting-trigger.sql` (trigger `prune_notifications_after_insert`; references non-existent column `created_at`, so it fails on MySQL because notifications has `notification_time`)
  - `combined.sql` concatenates the scripts.
- Schema creation is manual. The application relies on Hibernate validating/mapping to these tables at runtime; there is no Flyway/Liquibase and no `ddl-auto` setting.
- `users.joined_date` is mapped with `insertable = false, updatable = false` and expected to come from DB default.
- `posts` table uses `ENUM('ORIGINAL','REPLY','QUOTE')` while `PostTypeEnum` includes `RETWEET`; inserting `RETWEET` would fail on MySQL.
- `notifications` trigger pruning broken (see AUDIT_REPORT).

## 10. How the frontend communicates with the backend

- REST over HTTP(S): base URL from `VITE_SPRING_BOOT_APP`; every axios request passes `withCredentials: true` so the browser sends the `JSESSIONID` session cookie. Backend CORS allows credentials and exact origin from `twitter.frontend-url`.
- Auth flow: no bearer tokens. On login, backend returns literal string `success`/`failure: ...`; frontend then fetches `GET /user/{username}` with the session cookie and stores the user in React context. On reload, `GET /user/me` restores the session. Logout calls Spring Security's `/auth/logout`.
- Real-time: native WebSocket to `/ws` handled by STOMP (`stompjs`). No SockJS fallback (backend `.withSockJS()` is commented out). Client subscriptions target canonical `/user/notification`; server sends to numeric `userId` principal via `convertAndSendToUser(String.valueOf(notifiedUserId), "/notification", ...)`.
- Frontend errors: many service wrappers catch and log errors or return partial values; there is no global 401 redirect/interceptor.

## 11. How to run and build

### Prerequisites
- Java 17 (README says Java 21; actual POM/Dockerfile target 17).
- Node.js + npm compatible with Vite 7.
- MySQL server, and creation of the `twitter` database plus tables by running the scripts in `sql-scripts/` (except the broken trigger unless fixed; see audit).
- Cloudinary account and Giphy API key for full media/GIF functionality.

### Backend
1. Create `backend/.env` (optional; loaded via `spring.config.import=optional:file:.env[.properties]`) or set environment variables:
   - `REACT_WEBSITE_URL` (required; used by Spring's `${...}` placeholder resolution in `SecurityConfig` and `WebSocketConfig`)
   - `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`
2. Ensure MySQL is running and the `twitter` schema from `sql-scripts/` exists. Update `spring.datasource.username`/`password` (currently `root`/`root`) or override via environment/properties.
3. Run:
   ```bash
   cd backend
   ./mvnw spring-boot:run
   # or on Windows
   mvnw.cmd spring-boot:run
   ```
   Built jar: `./mvnw clean package` → `target/*.jar`; run `java -jar target/twitter-0.0.1-SNAPSHOT.jar`.
4. Backend listens on default port `8080` (no `server.port` override in `application.properties`; Dockerfile `EXPOSE 8080`).

### Frontend
1. `cd frontend && npm install`
2. Create `frontend/.env`:
   ```env
   VITE_GIPHY_API=your_giphy_api_key
   VITE_SPRING_BOOT_APP=http://localhost:8080
   ```
3. Run dev server `npm run dev` (Vite default port 5173; `server.host: true`, `allowedHosts: true`).
4. Production build: `npm run build` (runs `tsc -b && vite build`); preview with `npm run preview`. `frontend/public/_redirects` supports SPA fallback on Netlify-style hosts.

### Docker
- `backend/Dockerfile`: multi-stage build on `eclipse-temurin:17-jdk` and runtime `eclipse-temurin:17-jre`, copies `target/*.jar` to `app.jar`, exposes 8080. It does not provide env vars or MySQL; supply at runtime.
- `backend/compose.yaml`: only a MySQL service (`MYSQL_DATABASE=mydatabase`, `MYSQL_USER=myuser`, passwords `secret`/`verysecret`, port `3306`). It does not match the application's configured database (`twitter`) or credentials (`root`/`root`), and does not include an app service. It cannot be used unchanged to run the stack.

## 12. Important implementation details developers should know

- **Database schema is external**: entities have no DDL generation; changing an entity requires updating `sql-scripts/` (or another migration mechanism) manually.
- **No `@Transactional` on most multi-step write flows**: post deletion, like/bookmark/follow operations and notification writes are not wrapped in transactions. Account deletion is now transactional end-to-end (`UserServiceImpl#deleteUserAccount` plus `OrchestrationServiceImpl#deleteUserAccountAndLikesAndConnections`, with bulk like/bookmark/connection cleanup); `NotificationController#getUnreadNotificationsCount` also carries `@Transactional`.
- **Ownership/authorization is largely absent server-side**: endpoints accept client-supplied user IDs and post IDs and do not compare them with the authenticated principal (e.g., `deletePost`, `updateUserProfile`, `changePassword`, `markNotificationAsRead`, `deleteNotification`, like/bookmark creation). Account deletion now resolves the actor only from the security principal. The frontend hides some actions, but most other APIs still trust the request.
- **Account-deletion notification limitation**: notifications are left unchanged when an account is deleted (`notified_user_id` and `triggered_by_user_id` have no foreign keys). Notifications addressed to or triggered by a deleted user may remain and reference a missing user ID; frontend `NotificationItem` may fail to resolve the deleted actor. No notification cleanup/migration is performed.
- **Client-controlled entities**: `/post/addPost` accepts a `PostEntity` body (only bean-validation annotations on `User` fields; `PostEntity` has no validation annotations except text length column), likes/bookmarks accept raw entities. Client-supplied `userId` and nested `likedPost` are trusted.
- **`PostController#addPost` assumes `mediaList` is non-null** and iterates it; a JSON post without `mediaList` causes a `NullPointerException` (500) unless Jackson default keeps `new ArrayList<>()` (field default is initialized; verify unverified behavior with missing property).
- **Modulith verification**: `ModularityTest` is present, but cross-module internal imports and the `authentication` ↔ `orchestration` dependency cycle are statically visible and likely make `verify()` fail. Confirm with `mvnw test` against the current build (this task did not execute tests).
- **WebSocket handshake/message security unverified**: Notification push now uses the immutable numeric `userId` as the handshake principal name and canonical `/user/notification` client subscription (C-11 fixed); browser cookie handshake behavior and inbound STOMP authorization still need runtime/security verification (P-02).
- **Frontend/backend contract mismatches**:
  - Frontend `deleteMedia` sends `imageUrl` as request body, backend expects `@RequestParam imageUrl` → media deletion fails with missing parameter.
- **Timeline is global**: `getPostsForTimeline` queries `findAllByOrderByCreatedAtDesc(pageable)` without filtering by follows or visibility. Pagination is zero-based page number and size (frontend sends size 5).
- **N+1 / client fan-out**: timeline maps each post's lazy `mediaList`; `LikeServiceImpl#getLikedPostEntityByUserId` re-queries each post; `BookmarkController#getPostEntityBasedOnBookmarks` loops; frontend `PostCard` issues count queries per post and `SearchPage` fetches each user/post individually.
- **User entity exposure fixed**: `GET /user/getUserByUserId` and `POST /user/updateUserProfile` now return `UserDTO` via `UserToDtoMapper`; `User.password` is annotated with `@JsonIgnore`; frontend `User` type no longer includes `password` or `role`.
- **Config**: `application.properties` sets `server.servlet.session.cookie.same-site=none` and `secure=true`, which requires HTTPS in browsers; local HTTP dev may not send/store the cookie properly depending on browser behavior (**Unverified**). Logging is set to DEBUG for `org.springframework.web` and `org.springframework.security`.
- **Removed unused imports and logging cleanup**: unused Java imports were removed, all `System.out.println` diagnostics were replaced with SLF4J logging, and unused `NewPostEntity`, `TimelineService#generatePosts`, `useGenerateTimeline`, and unused frontend dependencies were removed. Backend compile and frontend typecheck were verified.

## 13. README inconsistencies

The existing `README.md` does not match the implementation in several places:

| README claim | Actual implementation |
|---|---|
| Java 21 badge and prerequisite (`README.md` lines 4, 134) | `backend/pom.xml` `<java.version>17</java.version>`; `backend/Dockerfile` uses `eclipse-temurin:17-jdk` / `17-jre` |
| Spring Boot 3.5 badge (line 5) | Parent POM is Spring Boot `4.0.6` |
| Database is "NeonDB (PostgreSQL)" / lists both NeonDB and MySQL (lines 15, 50) | Only MySQL is configured in `application.properties`; PostgreSQL dependency is commented out in `pom.xml`; SQL scripts are MySQL-specific |
| "includes ... open-feign clients" (line 16) | No Feign or OpenFeign dependency/client exists anywhere in backend |
| "MySQL triggers (initially)" / tech stack mentions MySQL triggers (lines 16, 48) | Only one trigger script exists, and it references a non-existent column (`created_at`) so it cannot be created/run as-is; the app does not rely on triggers |
| "Personalized timeline with ... private likes" (line 254) | `/timeline/generate` returns all posts globally, newest-first; likes/bookmarks are retrieved via separate public-by-userId endpoints; no privacy filtering exists |
| Suggested people algorithm: "All users – Followed users = Not Followed" (lines 232-237) | Matches now: `generateFollowSuggestions` → `ConnectionService#getUserFollowees` (`findAllByFollowerId`, maps `followeeId`) → `getSuggestionsForFollowers` excludes current user and actual followees; still loads all users and shuffles 4 (performance tracked separately) |
| Backend env setup lists only Cloudinary variables (lines 186-192) | `twitter.frontend-url=${REACT_WEBSITE_URL}` is required; missing `REACT_WEBSITE_URL` fails startup during property resolution |
| License badge says MIT (line 11), while License section says "All Rights Reserved" and links `./LICENSE` | No `LICENSE` file exists in the repository; badge and text contradict each other |
| Tech stack "Frontend: React, Vite, TanStack Query, React Easy Crop" | Accurate but incomplete; also includes React Router 7, axios, STOMP WebSocket client, MUI, Giphy, etc. |
| README says project can be "deployed easily" | No CI/CD workflow, no frontend Dockerfile, `backend/compose.yaml` has mismatched DB name/credentials and no app service, `docker build twitter.txt` is a manual note |

The README also omits the broken trigger and the setup note that SQL scripts must be executed manually; this document records the actual state rather than changing the README.
