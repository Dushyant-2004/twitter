# Engineering Audit Report

This audit is based on static inspection of the repository and a successful backend compile (`mvnw -o -DskipTests compile`). Runtime behavior requiring a live MySQL instance, browser, or WebSocket connection is marked **Unverified** where relevant. Findings are separated into **Confirmed problems**, **Potential risks**, and **Optional improvements**.

Severity scale: **Critical**, **High**, **Medium**, **Low**.

## Jump to findings

**Confirmed problems**
1. [C-01 — Missing authorization and ownership checks on most write endpoints](#c-01)
2. [C-03 — Spring Modulith boundary violations and dependency cycle](#c-03)
3. [C-05 — Timeline is global, not personalized; visibility/follow graph ignored](#c-05)
4. [C-09 — Media deletion contract mismatch between frontend and backend](#c-09)
5. [C-10 — Multi-step write flows are not transactional](#c-10)
6. [C-12 — N+1 query patterns and eager loading across backend](#c-12)
7. [C-13 — Missing indexes and foreign keys in SQL schema](#c-13)
8. [C-14 — CSRF disabled while using cookie-based sessions with credentialed CORS](#c-14)
9. [C-15 — Manual login does not rotate session ID (session fixation risk)](#c-15)
10. [C-16 — Session cookie settings may break local HTTP development](#c-16)
11. [C-17 — Weak/absent server-side input validation and entity over-posting](#c-17)
12. [C-18 — File upload validation and deletion authorization insufficient](#c-18)
13. [C-19 — Credentials and sensitive parameters sent in query strings; DEBUG logging enabled](#c-19)
14. [C-20 — Schema/entity mismatch for `RETWEET` enum and schema portability issues (partially resolved)](#c-20)
15. [C-21 — Registration race / duplicate email possible; save conflicts surface as 500](#c-21)
16. [C-22 — Inconsistent error handling and HTTP status usage](#c-22)
17. [C-23 — Count endpoints load full rows instead of using count queries](#c-23)
18. [C-26 — Frontend request fan-out and stale-time configuration](#c-26)
19. [C-27 — Test coverage is effectively absent](#c-27)
20. [C-28 — Deployment, configuration, and environment handling gaps (partially resolved)](#c-28)
21. [C-29 — `UserPrincipal` hardcodes `ROLE_USER` authority regardless of assigned role](#c-29)
22. [C-30 — Unbounded in-memory operations and entity serialization risks](#c-30)

**Potential risks**
23. [P-01 — Modularity test failure is inferred, not executed](#p-01)
24. [P-02 — WebSocket handshake authentication and delivery unverified](#p-02)
25. [P-03 — `joined_date` mapping behavior](#p-03)
26. [P-04 — Open Session in View masks lazy-loading bugs](#p-04)
27. [P-05 — Frontend optimistic/error state and 401 handling](#p-05)
28. [P-06 — Test/build environment requirements](#p-06)
29. [P-07 — Generic type/JSON serialization cycles when entities change](#p-07)

**Optional improvements**
30. [O-01 — Replace entity-accepting/returning endpoints with request/response DTOs and Bean Validation](#o-01)
31. [O-02 — Adopt Spring Modulith events for decoupling notifications](#o-02)
32. [O-03 — Introduce database migrations (Flyway/Liquibase)](#o-03)
33. [O-04 — CI/CD and quality gates](#o-04)
34. [O-05 — Frontend performance cleanup](#o-05)
35. [O-06 — Observability and operations](#o-06)

---

## 0. Changes applied after the initial audit

Fully resolved findings (C-02, C-04, C-06, C-07, C-08, C-11, C-24, C-25, C-31) were removed from the findings list below so the report shows only open work. Partially resolved findings remain with notes on what was done and what is left.

- **OpenFeign removal (documentation):** The unused OpenFeign mention was removed from `README.md`. No Feign dependency or client exists in the backend.
- **MySQL notification pruning fixed:** MySQL cannot modify the table that invoked a trigger (ERROR 1442), so the old trigger was fundamentally invalid. Replaced `sql-scripts/make-notification-deleting-trigger.sql` with `sql-scripts/mysql/create-notification-pruning.sql`: a `prune_notifications` stored procedure plus hourly `prune_notifications_event` using `notification_time` (the old SQL referenced non-existent `created_at`). Requires MySQL Event Scheduler enabled (`SET GLOBAL event_scheduler = ON;`).
- **NeonDB / PostgreSQL scripts added:** `sql-scripts/neon/` now contains PostgreSQL-compatible scripts (identity columns, `VARCHAR` + `CHECK` constraints for enums, `plpgsql` pruning trigger using `notification_time`, and a `combined.sql`). The original scripts moved to `sql-scripts/mysql/`.
- **License fixed:** `README.md` badge and License section now agree on MIT, and a root `LICENSE` file (MIT, Copyright (c) 2026 Shashank Verma) was added.
- **README corrected:** Removed OpenFeign claim; corrected Java version (17), Spring Boot version (4.0.6), database setup for both MySQL and NeonDB/PostgreSQL, added `REACT_WEBSITE_URL` setup, documented trigger/event behavior, and updated timeline/suggestion descriptions to match actual behavior.
- **Dead code and unused dependencies removed:** Deleted unused `NewPostEntity`; removed unused `TimelineService#generatePosts`, unused `UserService` field from `OrchestrationServiceImpl`, unused `useGenerateTimeline` hook, and unused frontend dependencies (`jwt-decode`, `sockjs`, `stomp-client`, `net`, `@types/sockjs-client`); removed noisy logs and added WebSocket cleanup in `frontend/src/App.tsx`.
- **Structured logging:** Replaced all Java `System.out.println` diagnostics with SLF4J (`@Slf4j`) logging at appropriate levels and removed entity/payload debug printing. Removed unused imports earlier; backend compiles successfully (`BUILD SUCCESS`) and frontend typecheck passes.
- **User DTO responses and password exposure fixed:** `GET /user/getUserByUserId` and `POST /user/updateUserProfile` now return `UserDTO` via `UserToDtoMapper` instead of the raw `User` entity. Added `@JsonIgnore` on `User.password` as defense in depth. Removed `password` and `role` from the frontend `User` response type.
- **Account deletion connection cleanup fixed (C-06):** `ConnectionServiceImpl#deleteAllConnectionsByUserId` now performs one transactional bulk delete (`ConnectionRepository#deleteAllByUserId`: `followerId = :userId OR followeeId = :userId`) so both follower and followee rows are removed. Added `connections` foreign keys to `users(user_id)` with `ON DELETE CASCADE ON UPDATE CASCADE` plus a `followee_id` index in the MySQL and Neon scripts, and regenerated both `combined.sql` files. Posts and media remain untouched by account deletion, as intended.
- **Account deletion secured and made transactional (C-01/C-10/C-19 subset):** `POST /user/deleteAccount` now accepts only a JSON body `{ "password": "..." }` (`DeleteAccountRequest`), derives the actor from the authenticated `AuthenticatedUser` principal (no client-supplied username/ID), and verifies the password before any mutation. The obsolete `POST /post/deletePostsOfUser` endpoint and frontend `deleteAllUsersPosts` helper were removed, so posts/replies/quotes/media are preserved. `UserServiceImpl#deleteUserAccount` runs like/bookmark/connection cleanup, `users_roles` link removal, and user deletion in one transaction; like/bookmark cleanup now uses bulk `@Modifying` JPQL deletes and propagates failures instead of swallowing them. The HTTP session/security context is invalidated only after deletion succeeds. Notifications referencing deleted users are intentionally left unchanged (existing behavior). Other C-01 ownership gaps and C-19 query-param endpoints remain open.
- **Unfollow fixed end-to-end (C-04):** `frontend/src/api/service/ConnectionService.ts#deleteConnectionByBothIds` now posts to `/connection/deleteConnectionByFollowerAndFolloweeId`, matching `ConnectionController`. The unfollow button in `frontend/src/components/connections/ConnectionItem.tsx` now calls `UnfollowUser`, stops click propagation so it does not navigate to the profile page, surfaces success/failure with a toast, and invalidates `["connections"]` queries after success. Errors from the request are also handled. Frontend typecheck and backend compile passed.
- **Unread notification badge refreshed after read:** `NotificationPage.tsx` had a timer-registry bug: its effect cleanup cleared pending read timers but left their IDs in the `timeouts` ref, so after any list refetch (for example a WebSocket update or window refocus) unread notifications were never marked read again until a full page reload. Cleanup now resets the registry. `useGetUnreadNotificationsCount` now treats `0` as a valid response instead of throwing. A shared helper (`frontend/src/methods/NotificationMethods.ts`) marks a notification read and optimistically updates both the notification list cache and `["user-unread-notifications-count", userId]`, then invalidates both keys to resync. The observer marks visible unread items after 3 seconds, and clicking an item marks it read immediately. `SocketClient.tsx` now also invalidates the unread-count query when a WebSocket notification arrives, so the sidebar badge updates live.
- **Followees and follow suggestions fixed (C-07):** `ConnectionServiceImpl#getUserFollowees` now reads the users the given user follows (`findAllByFollowerId`, mapping `followeeId`) instead of followers. `TimelineService#getFollowees` delegates to `getUserFollowees`, so `generateFollowSuggestions` passes actual followees to `getSuggestionsForFollowers` and excludes users the current user already follows (plus the user themself).
- **Frontend WebSocket reload race fixed (no separate finding ID):** On reload, React StrictMode double-invoked the `App.tsx` effect. Cleanup called STOMP `disconnect()` while the old socket was still `CONNECTING`, causing `InvalidStateError: Failed to execute 'send' on 'WebSocket': Still in CONNECTING state`; a stale connect callback could also subscribe on the newer socket before it opened. `SocketClient.tsx` now tracks the active STOMP client/subscription, closes connecting raw sockets safely without sending a frame, ignores stale callbacks, and subscribes only when `client.connected` is true and `ws.readyState === WebSocket.OPEN`. `App.tsx` passes the connected client to `subscribeToNotifications`. Frontend typecheck passed.
- **WebSocket notification delivery fixed (C-11):** The STOMP handshake principal used the username as its `getName()`, while `NotificationServiceImpl#sendNotification` sends with `convertAndSendToUser(String.valueOf(notifiedUserId), "/notification", ...)`; the frontend also subscribed to `/user/${userId}/notification`. Spring's user destination resolver matches on principal name and expects client subscriptions under `/user/<destination>` without a username segment, so numeric sends did not target the username-keyed subscription. Added public `AuthenticatedUser` interface implemented by `UserPrincipal` exposing the immutable `userId`; `WebSocketConfig` now installs a custom `DefaultHandshakeHandler` on `/ws` whose principal name is `String.valueOf(userId)` (derived only from the authenticated session principal). `SocketClient.tsx` now subscribes to canonical `/user/notification`, which the resolver maps to the current session while server sends target that numeric principal. Backend compile and frontend typecheck passed; live browser delivery still requires local verification.

Findings below are marked **[Partially resolved]** where some work was done; unmarked findings remain open as originally reported.

---

## 1. Confirmed problems

<a id="c-01"></a>

### C-01 — Missing authorization and ownership checks on most write endpoints
- **Severity:** Critical
- **Category:** Security / Authorization
- **Relevant files/classes:**
  - `backend/src/main/java/com/social/twitter/posting/posts/internal/controller/PostController.java` (`deletePost`, `deletePostsOfUser`, `addPost`)
  - `backend/src/main/java/com/social/twitter/authentication/internal/controller/UserController.java` (`updateUserProfile`, `updateUsername`, `changePassword`, `deleteAccount`)
  - `backend/src/main/java/com/social/twitter/connections/internal/controller/ConnectionController.java` (all write endpoints)
  - `backend/src/main/java/com/social/twitter/posting/likes/internal/controller/LikeController.java` (`addLike`, `deleteLikeEntity`)
  - `backend/src/main/java/com/social/twitter/posting/bookmarks/internal/controller/BookmarkController.java` (`addBookmark`, `removeBookmark`)
  - `backend/src/main/java/com/social/twitter/notification/internal/controller/NotificationController.java` (`sendNotification`, `markNotificationAsRead`, `deleteNotification`, list/count by `userId`)
  - `backend/src/main/java/com/social/twitter/media/internal/controller/MediaController.java` (`deleteMedia`)
  - `backend/src/main/java/com/social/twitter/authentication/internal/config/SecurityConfig.java` (only URL-level authenticated rule, no method security)
- **Actual problem:** Spring Security only requires that a request is authenticated. Controllers accept client-supplied `userId`, `username`, `postId`, `notificationId`, and full entities; they never compare them with `SecurityContextHolder` principal. Any logged-in user can delete another user's post, update another profile, change another user's password or username, delete another account (with its password if known), mark/delete another user's notifications, create likes/bookmarks as another user, or delete arbitrary Cloudinary assets by URL. `createFollowNotification` and `createLikeNotification` similarly trust supplied IDs.
- **Why it matters:** Full horizontal privilege escalation; a single logged-in account can tamper with or destroy any other account's data.
- **Recommended solution:** Resolve the authenticated user ID server-side from the principal (`UserService#getUserByUsername(authentication.getName())`) and ignore client-supplied actor IDs. Enforce ownership/role checks in services for every mutation. Enable `@EnableMethodSecurity` or centralize checks; restrict proxy endpoints (`sendNotification`, delete-by-id) to internal/admin use.
- **Expected benefits:** Prevents account takeover/data tampering; makes API safe even if frontend hides controls.
- **Potential regression risks:** Frontend currently sends many IDs and may rely on cross-user reads (e.g., viewing another profile, post, follower list). Read endpoints can remain open to authenticated users; write checks must be scoped carefully. Existing clients must stop relying on passing other users' IDs for writes.

<a id="c-03"></a>

### C-03 — Spring Modulith boundary violations and dependency cycle
- **Severity:** High
- **Category:** Architecture / Module boundaries
- **Relevant files/classes:**
  - `posting/likes/internal/service/LikeServiceImpl.java` imports `posting.posts.internal.entity.PostEntity`, `posting.posts.internal.repository.PostRepository`
  - `posting/likes/internal/entity/LikeEntity.java`, `posting/bookmarks/internal/entity/BookmarkEntity.java`, `posting/posts/internal/entity/PostEntity.java` cross-import each other's `internal.entity` classes
  - `posting/bookmarks/internal/controller/BookmarkController.java` imports `posting.posts.internal.entity.PostEntity`
  - `authentication/internal/controller/UserController.java` imports `orchestration.OrchestrationService` (the previously injected unused `authentication.UserService` in `OrchestrationServiceImpl` was removed)
  - `backend/src/test/java/com/social/twitter/ModularityTest.java`
- **Actual problem:** Modules import other modules' `internal` packages. The `authentication` ↔ `orchestration` cycle was created by an unused `UserService` injection in `OrchestrationServiceImpl`; that field was removed, but `UserController` still reaches into orchestration and the cross-internal imports remain. `ModularityTests.verifiesModularStructure` calls `ApplicationModules.of(TwitterApplication.class).verify()` and is expected to fail (test execution not run here; **Unverified** exact failure list). Public interfaces also expose internal entities, and named interfaces exist only for `posting` submodules and `timeline` allowed dependencies.
- **Why it matters:** Boundary erosion defeats the purpose of the modulith, blocks safe refactoring, and fails the modularity test/CI gate. The one known cycle edge was removed, but authentication controllers still depend on orchestration cleanup logic.
- **Recommended solution:** Introduce module-owned DTOs/public query APIs (e.g., `PostQueryService`/`PostSummary`), move shared cross-domain relations to IDs or an explicit public `posting::dto`, remove cross-internal entity mappings (likes/bookmarks should reference post ID or consume a public post API). Move account deletion orchestration to a top-level coordinator invoked outside `authentication`, or emit an event. Run `mvnw test` to confirm `ModularityTests` passes.
- **Expected benefits:** Verifiable module boundaries, cycle-free dependency graph, easier extraction/refactoring.
- **Potential regression risks:** JPA entity relationships across modules need careful migration (e.g., fetching post details for likes/bookmarks); changes touch serialized response shapes and queries.

<a id="c-05"></a>

### C-05 — Timeline is global, not personalized; visibility/follow graph ignored
- **Severity:** High
- **Category:** Architecture / Product functionality
- **Relevant files/classes:** `posting/posts/internal/service/PostServiceImpl.java#getPostsForTimeline`, `posting/posts/internal/repository/PostRepository.java#findAllByOrderByCreatedAtDesc`, `timeline/internal/controller/TimelineController.java#generatePosts`, `frontend/src/api/query/PostQueries.ts#useGetTimeline`
- **Actual problem:** The timeline endpoint executes `findAllByOrderByCreatedAtDesc(pageable)` and returns every post (including replies and quote retweets) regardless of who the user follows or the post's visibility (`PRIVATE`, `FOLLOWERS`). README claims a "Personalized timeline ... private likes" and follow-based suggestions, but no such filter exists; the timeline controller does not use the follow graph.
- **Why it matters:** Private/followers-only semantics do not exist; user feeds are noisy; expected social graph behavior is absent. This also leaks posts marked private (though all posts are visible by design in current code).
- **Recommended solution:** Implement a filtered query: posts by the authenticated user plus followees (join `connections`), filter `visibility` appropriately, exclude reply-only rows from main feed if desired, order by `createdAt desc`; derive user ID from principal. Decide whether `PostVisibilityEnum` is enforced.
- **Expected benefits:** Correct personalized feed and privacy enforcement; aligns README claims with behavior.
- **Potential regression risks:** Query complexity and pagination; existing users may see fewer posts; needs indexes on `posts(user_id, created_at)` and `connections(follower_id)`.

<a id="c-09"></a>

### C-09 — Media deletion contract mismatch between frontend and backend
- **Severity:** Medium
- **Category:** Code quality / Frontend-backend contract
- **Relevant files/classes:** `frontend/src/api/service/MediaService.ts#deleteMedia`, `media/internal/controller/MediaController.java#deleteMedia`
- **Actual problem:** Frontend sends `imageUrl` as the raw axios request body; backend declares `@RequestParam String imageUrl`. Spring returns 400 (missing required parameter) unless the URL happens to be encoded as a query param. `EditProfileModal` uses this to remove profile/background photos.
- **Why it matters:** Removing/replacing profile or background photos via this path fails; users may see errors or stale photos.
- **Recommended solution:** Send `{ params: { imageUrl } }` from axios (or change backend to accept a JSON body, consistent with other endpoints). Add integration test for media deletion.
- **Expected benefits:** Profile/background photo deletion works.
- **Potential regression risks:** Low; coordinate with any other `deleteMedia` callers (currently only `EditProfileModal`).

<a id="c-10"></a>

### C-10 — Multi-step write flows are not transactional
- **Severity:** High
- **Category:** Database / Transaction management
- **Relevant files/classes:** `orchestration/service/OrchestrationServiceImpl.java`, `authentication/internal/controller/UserController.java#deleteAccount`, `posting/posts/internal/service/PostServiceImpl.java#addPost` / `deletePostByPostId`, `connections/internal/service/ConnectionServiceImpl.java`, `posting/likes/internal/service/LikeServiceImpl.java`, `posting/bookmarks/internal/service/BookmarkServiceImpl.java`
- **Actual problem:** Only `UserServiceImpl#deleteUser` and `NotificationController#getUnreadNotificationsCount` are annotated `@Transactional`. Account deletion performs like cleanup, bookmark cleanup, connection cleanup, then user delete as separate transactions; partial failure leaves inconsistent data. Post creation saves a post then creates notifications separately (mention failures swallowed; quote/reply failures throw after post committed). Post deletion deletes media rows and post in separate repository transactions, with external Cloudinary calls interleaved. Bulk deletes loop per-entity deletes.
- **Why it matters:** Failures/data races produce orphaned rows, partially deleted accounts, inconsistent notification state, and extra round-trips.
- **Recommended solution:** Annotate service-level use cases with `@Transactional` (account deletion orchestration, post create/delete, like/bookmark/follow mutations, bulk deletes). Keep external HTTP calls (Cloudinary) outside DB transactions or handle compensation; use `@TransactionalEventListener`/events for notifications if moving to Modulith events. Batch deletes with `deleteAll`/derived delete queries.
- **Expected benefits:** Atomicity and consistency; fewer connection round trips.
- **Potential regression risks:** Lazy-loaded entity access outside transaction (especially JSON serialization after controller returns); external calls inside transactions can hold locks — restructure carefully and add tests.

<a id="c-12"></a>

### C-12 — N+1 query patterns and eager loading across backend
- **Severity:** Medium
- **Category:** Performance / Database
- **Relevant files/classes:**
  - `posting/posts/dto/PostMapper.java#mapPostEntityToPostDTO` (accesses lazy `mediaList` per post during timeline page mapping)
  - `posting/likes/internal/service/LikeServiceImpl.java#getLikedPostEntityByUserId` (loops likes and calls `postRepository.findByPostId` for each)
  - `posting/bookmarks/internal/controller/BookmarkController.java#getPostEntityBasedOnBookmarks` (loops bookmarks and calls `postService.findPostByPostId` each)
  - `posting/posts/internal/service/PostServiceImpl.java#getPostIds` (loops users and queries posts each)
  - `posting/posts/internal/controller/PostController.java#getPostIDs` (same loop)
  - `connections/internal/service/ConnectionServiceImpl.java` and `authentication/internal/entity/User.java` (EAGER `@OneToOne` role loaded for every user lookup)
  - `authentication/internal/service/UserServiceImpl.java#getSuggestionsForFollowers` (loads all users into memory)
- **Actual problem:** Multiple endpoints perform one query per row; timeline mapping triggers one media query per post (open-in-view default true); suggestions load full `users` table and shuffle in memory.
- **Why it matters:** Latency grows linearly with page/result size; database load; memory pressure for large tables.
- **Recommended solution:** Use `@EntityGraph(attributePaths = "mediaList")`/join fetch for timeline; project directly to DTOs; add repository methods that load posts by ID list in one `findAllById`; paginate/limit suggestions in DB (`Pageable` + random/ordered strategy); make role fetch lazy or use join fetch where needed.
- **Expected benefits:** Fewer queries, better p95 latency, bounded memory.
- **Potential regression risks:** DTO mapping changes response shape; join fetch pagination with collections requires `distinct` or two-step query to avoid in-memory pagination warnings.

<a id="c-13"></a>

### C-13 — Missing indexes and foreign keys in SQL schema
- **Severity:** Medium
- **Category:** Database / Schema
- **Relevant files:** `sql-scripts/mysql/create-posting-database-table.sql`, `sql-scripts/mysql/create-likes-table.sql`, `sql-scripts/mysql/create-bookmarks-table.sql`, `sql-scripts/mysql/create-follower-followee-table.sql`, `sql-scripts/mysql/create-authentication-table.sql`, `sql-scripts/mysql/create-notifications-table.sql`, with equivalent `sql-scripts/neon/` scripts
- **Actual problem:**
  - `posts`: no indexes on `user_id`, `created_at`, `quoted_post_id`, `reply_to_post_id`; timeline query `ORDER BY created_at DESC` and profile query by `user_id` scan/sort all rows. No FK on `user_id`.
  - `post_media`: no FK/index on `user_id`.
  - `likes`: unique `(liked_by_user_id, liked_post_id)` covers lookups by both, but no index on `liked_post_id` alone for counting by post; no FK on `liked_by_user_id`.
  - `bookmarks`: unique `(bookmarked_by_user_id, bookmarked_post_id)` but no FK on either column, though JPA maps `bookmarkedPost` as `@ManyToOne`.
  - `connections`: unique `(follower_id, followee_id)`; `followee_id` index and FKs to `users(user_id)` with `ON DELETE CASCADE ON UPDATE CASCADE` were added with the C-06 fix in both MySQL and Neon scripts.
  - `notifications`: indexes separately on `notified_user_id`, `notification_status`, `notification_time`; queries filter notified_user and order by time, and count by user+status — composite indexes `(notified_user_id, notification_time)` and `(notified_user_id, notification_status)` are better.
  - `users.email` not unique despite availability check; `roles.role_name` not unique; `users_roles` FKs use NO ACTION.
- **Why it matters:** Full-table scans/sorts on core queries; orphaned rows; email duplicates possible at DB level.
- **Recommended solution:** Add indexes/FKs in migration scripts; add unique constraint on `users.email` if product requires; consider `ON DELETE CASCADE`/`SET NULL` where appropriate. Keep JPA mapping and DDL in sync.
- **Expected benefits:** Faster queries, referential integrity.
- **Potential regression risks:** Adding FKs may fail on existing orphaned data (run cleanup first); unique email might reject existing duplicates; index build locks tables during migration.

<a id="c-14"></a>

### C-14 — CSRF disabled while using cookie-based sessions with credentialed CORS
- **Severity:** Medium
- **Category:** Security / CSRF
- **Relevant files/classes:** `authentication/internal/config/SecurityConfig.java` (`.csrf(AbstractHttpConfigurer::disable)`, `allowCredentials(true)`, `same-site=none`, `secure=true`)
- **Actual problem:** Session cookies authenticate requests; CSRF protection is explicitly disabled. Many endpoints accept query parameters or form parameters (`updateUsername`, `changePassword`, `deleteAccount`, `deletePost`, `addConnection`, `removeBookmark`, `markNotificationAsRead`, etc.). Cookies with `SameSite=None` can be sent on cross-site requests. CORS restricts reading responses but does not block simple cross-site POSTs from being processed.
- **Why it matters:** A malicious site could submit state-changing requests using a logged-in user's session (previous password knowledge needed for password-protected endpoints, but many endpoints such as `deletePost?postId=`, `addConnection`, `markNotificationAsRead` need no password). Frontend-only CSRF token absence makes it worse.
- **Recommended solution:** Enable CSRF protection using Spring Security's cookie-to-header pattern (`CookieCsrfTokenRepository.withHttpOnlyFalse()` + axios `xsrf` config) or `SameSite=Strict/Lax` where compatible. Keep `allowCredentials(true)` only for the configured origin.
- **Expected benefits:** Blocks cross-site request forgery while preserving SPA flow.
- **Potential regression risks:** Requires frontend to send CSRF token and handle token refresh; `SameSite` change may affect cross-origin dev setups (different ports are same-site but cross-origin; verify deployment domains).

<a id="c-15"></a>

### C-15 — Manual login does not rotate session ID (session fixation risk)
- **Severity:** Medium
- **Category:** Security / Session management
- **Relevant files/classes:** `authentication/internal/controller/AuthController.java#login`
- **Actual problem:** Login calls `request.getSession(true)` and stores the `SecurityContext` manually; it does not call `request.changeSessionId()` before/after authentication nor use Spring Security's `UsernamePasswordAuthenticationFilter` (which handles session fixation protection by default). An attacker who can pre-set a victim's session cookie could reuse a known session ID after login (subject to cookie flags).
- **Why it matters:** Session fixation enables session hijacking after a victim logs in.
- **Recommended solution:** Rotate session ID on login (`request.changeSessionId()`) and invalidate old session attributes as appropriate, or migrate authentication to Spring Security's standard filter chain (`formLogin`/custom `AuthenticationFilter`). Add logout session invalidation test.
- **Expected benefits:** Mitigates session fixation; aligns with Spring Security best practices.
- **Potential regression risks:** Frontend login flow reads response and then calls `/user/{username}`; session rotation is transparent if cookies are updated by response. Verify cookie attributes and CORS.

<a id="c-16"></a>

### C-16 — Session cookie settings may break local HTTP development
- **Severity:** Medium
- **Category:** Configuration / Session security
- **Relevant files:** `backend/src/main/resources/application.properties` (`server.servlet.session.cookie.same-site=none`, `server.servlet.session.cookie.secure=true`)
- **Actual problem:** `Secure` cookies are not sent over plain HTTP (except some browsers treat localhost specially, behavior varies — **Unverified**). README setup instructs running frontend on localhost and backend on `http://localhost:8080`; `withCredentials` login relies on `JSESSIONID`. On browsers that reject `Secure` cookies over HTTP, session login may appear to succeed then `/user/me` fails.
- **Why it matters:** Developers following README may be unable to log in; production cross-site deployments need `SameSite=None; Secure`, but local dev should be configurable per profile.
- **Recommended solution:** Move cookie flags to environment/profile-specific configuration (`application-dev.properties` vs `application-prod.properties`); document HTTPS requirement for `SameSite=None; Secure`. Use `SameSite=Lax` with same-site deployment or consistent env override.
- **Expected benefits:** Reliable local dev and explicit production security settings.
- **Potential regression risks:** Production cross-origin cookies need `None; Secure`; splitting profiles must preserve those settings in deployment.

<a id="c-17"></a>

### C-17 — Weak/absent server-side input validation and entity over-posting
- **Severity:** High
- **Category:** Security / Input validation
- **Relevant files/classes:** `authentication/internal/dto/LoginRequest.java`, `RegistrationRequest.java`, `authentication/internal/controller/AuthController.java`, `UserController.java`, `posting/posts/internal/controller/PostController.java`, `posting/posts/internal/entity/PostEntity.java`, `posting/likes/.../LikeController.java`, `posting/bookmarks/.../BookmarkController.java`
- **Actual problem:** `LoginRequest` and `RegistrationRequest` have no Bean Validation annotations; `RegistrationRequest` is annotated `@Valid` in `AuthController#register` but there are no constraints to enforce. `PostEntity` has no `@Size(max=300)`/`@NotBlank` on `postText`, no validation of `postType`/`visibility`, and accepts a full entity including `userId`, IDs, timestamps. `UserController` accepts query params with no length/format validation (`updateUsername` doesn't validate new username length/characters or check availability; `changePassword` doesn't call `validatePassword`). `@Valid` on `/post/addPost` validates entity annotations (username-only constraints are not applicable to PostEntity). Likes/bookmarks accept client-provided full nested `PostEntity`/IDs.
- **Why it matters:** Malformed data enters DB (or fails with 500), over-posting sets fields like `userId`/timestamps (timestamps are overridden, userId is not), stored XSS risk via unescaped fields rendered in React (React escapes by default, but URLs and rich text render paths need checks), oversized text causes DB errors.
- **Recommended solution:** Define request DTOs with `jakarta.validation` annotations (`@NotBlank`, `@Size`, custom password/username validators), validate nested media list and count, reject unknown/immutable fields by using DTOs rather than JPA entities, normalize inputs, return 400 with field errors via `@ControllerAdvice`.
- **Expected benefits:** Reliable 4xx responses, prevents mass assignment and malformed data.
- **Potential regression risks:** Stricter validation may reject existing frontend payloads (e.g., empty post text for media-only posts, Giphy URL fields). Align DTO rules with UI behavior first.

<a id="c-18"></a>

### C-18 — File upload validation and deletion authorization insufficient
- **Severity:** Medium
- **Category:** Security / File uploads
- **Relevant files/classes:** `media/internal/controller/MediaController.java`, `media/internal/service/MediaServiceImpl.java`, `posting/posts/internal/service/PostServiceImpl.java#deletePostByPostId`
- **Actual problem:** Backend checks only `multipartFile.isEmpty()`. No allow-list of MIME types/extensions, no magic-byte validation, no per-user upload quota, no size check below servlet 20MB, and `getBytes()` loads whole file into memory. `deleteMedia` accepts any URL and extracts a public ID after `/upload/` to delete from Cloudinary. `PostServiceImpl#deletePostByPostId` checks only `mediaUrl.contains("res.cloudinary")` before deleting; any authenticated user can supply an arbitrary postId/URLs (see [C-01](#c-01)).
- **Why it matters:** Arbitrary file types can be uploaded and served from Cloudinary (abuse, malware hosting, quota exhaustion); IDOR on media deletion; memory pressure from 20MB reads.
- **Recommended solution:** Validate content type and magic bytes, restrict types to image/video allow-list, enforce per-user limits, stream uploads, verify ownership before delete, keep Cloudinary API secret server-side (already server-side), consider signed upload or server-side URL allow-list; return explicit error statuses.
- **Expected benefits:** Reduces abuse and storage abuse; safer memory use.
- **Potential regression risks:** Legitimate GIF/video types might be rejected if allow-list incomplete; frontend Giphy URLs may be blocked if authenticated-download approach changes.

<a id="c-19"></a>

### C-19 — Credentials and sensitive parameters sent in query strings; DEBUG logging enabled
- **Severity:** Medium
- **Category:** Security / Sensitive information exposure
- **Relevant files/classes:** `authentication/internal/controller/UserController.java` (`updateUsername`, `changePassword`, `deleteAccount` `@RequestParam`), `frontend/src/api/service/UserService.ts` (sends params), `backend/src/main/resources/application.properties` (`logging.level.org.springframework.web=DEBUG`, `logging.level.org.springframework.security=DEBUG`)
- **Actual problem:** Passwords (`oldPassword`, `newPassword`, `password`), usernames, and emails travel in URL query parameters, which are commonly logged by proxies, browsers, server access logs, and Spring DEBUG request logging. DEBUG logging for web/security can expose request details and security decisions in logs.
- **Why it matters:** Credentials leaking into logs/monitoring/history; DEBUG logging in production leaks PII and increases log volume.
- **Recommended solution:** Move credentials/profile changes to JSON request bodies over HTTPS; set logging levels per environment (INFO/WARN default); scrub sensitive fields from logs.
- **Expected benefits:** Prevents credential leakage; cleaner logs.
- **Potential regression risks:** Frontend and backend must be updated together for request bodies; update tests/docs accordingly.

<a id="c-20"></a>

### C-20 — Schema/entity mismatch for `RETWEET` enum and schema portability issues **[Partially resolved]**
- **Severity:** Medium
- **Category:** Database / Portability
- **Relevant files:** `posting/posts/internal/enums/PostTypeEnum.java` (has `RETWEET`), `sql-scripts/mysql/create-posting-database-table.sql` (`ENUM('ORIGINAL','REPLY','QUOTE')`), `sql-scripts/neon/create-posting-database-table.sql` (`CHECK (... 'ORIGINAL', 'REPLY', 'RETWEET', 'QUOTE')`), `notification/internal/entity/NotificationEntity.java` (`columnDefinition = "TIMESTAMP DEFAULT CURRENT_TIMESTAMP"`), SQL trigger syntax (`DELIMITER`, `CREATE TRIGGER`), `pom.xml` PostgreSQL dependency commented out
- **Actual problem:** `PostTypeEnum.RETWEET` cannot be persisted under the MySQL schema (enum lacks value). DDL uses MySQL-only `ENUM`, backticks, `ENGINE=InnoDB`, trigger `DELIMITER`; `notification_time` in `NotificationEntity` uses a MySQL-specific `columnDefinition`; `PostTypeEnum`/`PostVisibilityEnum` serialized to string. Only the MySQL JDBC driver is active and `spring.datasource.url` is MySQL; PostgreSQL driver is present but commented out. `PostEntity` references retweets, but no retweet feature exists.
- **What was done:** Added dedicated `sql-scripts/neon/` PostgreSQL scripts using `VARCHAR` + `CHECK` constraints (avoiding native enum mapping issues with Hibernate `@Enumerated(EnumType.STRING)`), including `RETWEET` in the `post_type` check to match the entity. Moved MySQL scripts to `sql-scripts/mysql/`. README now correctly documents MySQL default and how to switch to NeonDB/PostgreSQL (enable commented PostgreSQL dependency and update datasource config).
- **Still open:** MySQL `post_type` enum still lacks `RETWEET`; `NotificationEntity.columnDefinition` remains MySQL-specific; `pom.xml` PostgreSQL dependency remains commented and `application.properties` still defaults to MySQL. No live execution against Neon was performed (**Unverified at runtime**).
- **Recommended solution:** Decide DB target(s) and align schema/entity: add `RETWEET` to the MySQL enum (or remove the enum value if unsupported); replace `columnDefinition` with portable timestamp mapping/DB default; decide whether to activate PostgreSQL driver via profile/config; test both schemas.
- **Expected benefits:** Consistent persistence, accurate documentation, fewer runtime surprises.
- **Potential regression risks:** Schema migrations need existing data compatibility; changing MySQL enum affects schema; coordinate with API clients.

<a id="c-21"></a>

### C-21 — Registration race / duplicate email possible; save conflicts surface as 500
- **Severity:** Medium
- **Category:** Database / Code quality
- **Relevant files/classes:** `AuthController.java#register/validateAccount`, `authentication/internal/service/UserServiceImpl.java#addUser`, `sql-scripts/mysql/create-authentication-table.sql` and `sql-scripts/neon/create-authentication-table.sql` (`email` not unique, `username` unique), `posting/likes/.../LikeServiceImpl.java`, `posting/bookmarks/.../BookmarkServiceImpl.java`
- **Actual problem:** `validateAccount` checks email/username then inserts in a separate step (no transaction/locking); `users.email` is not unique, so concurrent registrations can create duplicate emails. Duplicate like/bookmark inserts violate DB unique constraints and propagate as unhandled `DataIntegrityViolationException` (500) instead of idempotent handling. `deleteAccount` checks password then deletes outside transaction; concurrent requests can race.
- **Why it matters:** Inconsistent accounts; poor API behavior under concurrency; duplicate likes trigger errors in UI.
- **Recommended solution:** Add DB unique constraint on `email` (if business requires) and handle `DataIntegrityViolationException` as 409; make like/bookmark creation idempotent (`exists` check + unique constraint, or upsert semantics); wrap registration validation+insert in transaction; test concurrency.
- **Expected benefits:** Reliable conflict handling and data consistency.
- **Potential regression risks:** Existing duplicate emails would block constraint creation; frontend must handle 409 responses gracefully.

<a id="c-22"></a>

### C-22 — Inconsistent error handling and HTTP status usage
- **Severity:** Medium
- **Category:** Code quality / Error handling
- **Relevant files/classes:** `AuthController.java` (returns plain strings `"failure: ..."` with 200 for login), `ConnectionServiceImpl`, `LikeServiceImpl`, `BookmarkServiceImpl`, `PostServiceImpl`, `UserController`, `MediaController` (catches errors and returns `null`/`"failure"` with 200), `PostController#addPost` (no media null guard), `MediaController` (throws `RuntimeException`/`IOException` raw)
- **Actual problem:** Many service methods catch all exceptions and return `"failure"` or `null`; controllers return these as 200 OK. Other paths throw raw exceptions producing default 500/400. Login response is a plain string requiring frontend string comparison. No global exception handler or consistent error DTO.
- **Why it matters:** Frontend can't reliably distinguish success/failure; HTTP semantics broken; debugging harder; failed Cloudinary deletion silently returns success in some flows.
- **Recommended solution:** Introduce exception hierarchy + `@RestControllerAdvice` returning consistent JSON error envelopes with proper 4xx/5xx; avoid catch-all in services (log and rethrow); use `ResponseEntity`/status codes; validate media list.
- **Expected benefits:** Predictable API contract and easier frontend handling.
- **Potential regression risks:** Frontend currently checks `result.data === "success"` in places (login, register) and handles responses loosely; update client alongside backend.

<a id="c-23"></a>

### C-23 — Count endpoints load full rows instead of using count queries
- **Severity:** Low
- **Category:** Performance / Database
- **Relevant files/classes:** `posting/likes/internal/controller/LikeController.java#getPostLikesCount`, `posting/bookmarks/internal/controller/BookmarkController.java#getPostBookmarkCount`
- **Actual problem:** Both fetch all matching entity rows and return `.size()` rather than repository `countBy...` queries.
- **Why it matters:** Unnecessary data transfer/entity hydration for popular posts; higher latency/memory.
- **Recommended solution:** Add `long countByLikedPost_PostId(Long postId)` and `long countByBookmarkedPost_PostId(Long postId)` and return them.
- **Expected benefits:** Cheap SQL `COUNT(*)`, lower memory.
- **Potential regression risks:** Return type changes `int` ↔ `long` (JSON number compatible in JS); verify frontend numeric types.

<a id="c-26"></a>

### C-26 — Frontend request fan-out and stale-time configuration
- **Severity:** Medium
- **Category:** Performance / Frontend API requests
- **Relevant files/classes:**
  - `frontend/src/pages/SearchPage.tsx` (one `getUserByUserId` and one `getPostByPostId` per search result ID)
  - `frontend/src/pages/HomePage.tsx` (fetches all user likes and bookmarks; per-`PostCard` count/quote/reply/quoted-post queries; IntersectionObserver created inside ref callback on every render)
  - `frontend/src/components/posts/PostCard.tsx` (multiple queries per card; staleTime 0)
  - `frontend/src/api/query/*.ts` (staleTime 0 across queries)
  - `frontend/src/pages/Layout.tsx` (per-suggestion `getUserByUserId` call via `Promise.all`)
- **Actual problem:** A timeline page of 5 posts can issue many parallel HTTP requests per post (author, likes count, bookmark count, quote count, replies, quoted post even when ID missing). Search emits 2N requests for N IDs. All queries have `staleTime: 0`, so remount/focus refetches. `HomePage` ref callback creates a new `IntersectionObserver` each render without explicit cleanup in the callback lifecycle.
- **Why it matters:** Slow page loads, server load amplification, potential observer leaks/duplicate `fetchNextPage` calls.
- **Recommended solution:** Return hydrated DTOs/counts from backend (or batch endpoints); use `useQueries`/shared cache with proper query keys and aggregation; set sensible `staleTime`; use `useRef` + `useEffect` for infinite-scroll observer with cleanup.
- **Expected benefits:** Fewer requests, faster UI, less server load.
- **Potential regression risks:** Caching changes can make stale data visible after mutations; ensure mutation invalidation covers affected keys.

<a id="c-27"></a>

### C-27 — Test coverage is effectively absent
- **Severity:** High
- **Category:** Testing
- **Relevant files:** `backend/src/test/java/com/social/twitter/ModularityTest.java`, `backend/src/test/java/com/social/twitter/TwitterApplicationTests.java`; no frontend tests (`frontend/package.json` has no test script/dependency)
- **Actual problem:** Only two tests exist: a modularity verification test (likely failing per [C-03](#c-03); **Unverified** execution) and a `@SpringBootTest` context load that requires a live MySQL datasource and environment placeholders. No unit, integration, controller, security, repository, WebSocket, or frontend tests cover authentication, ownership authorization, post/like/bookmark/follow/notification/timeline behavior.
- **Why it matters:** Regressions go undetected; the known contract/logic bugs (such as [C-09](#c-09), and previously the fixed C-04 unfollow mismatch) could have been caught by basic tests; refactoring is unsafe.
- **Recommended solution:** Add unit tests for services (Mockito) and integration tests (Testcontainers MySQL or H2 compatibility if schema adjusted; MockMvc with security context), contract tests for frontend axios calls, and WebSocket/STOMP integration test. Add frontend tests (Vitest + React Testing Library) for critical components. Make tests run in CI with required env stubs.
- **Expected benefits:** Confidence in fixes and refactors, catches boundary violations early.
- **Potential regression risks:** Tests requiring DB/Cloudinary env need Testcontainers/mocks; avoid brittle tests against exact response entities.

<a id="c-28"></a>

### C-28 — Deployment, configuration, and environment handling gaps **[Partially resolved]**
- **Severity:** Medium
- **Category:** Deployment / Configuration
- **Relevant files:** `backend/src/main/resources/application.properties`, `backend/Dockerfile`, `backend/compose.yaml`, `docker build twitter.txt`, `README.md`, absence of CI config/frontend deployment config (only `frontend/public/_redirects`)
- **Original problem:**
  - Datasource credentials (`root`/`root`) hardcoded in `application.properties`; no env placeholders for DB credentials.
  - Required `REACT_WEBSITE_URL` placeholder not documented in README; startup fails if missing (placeholder resolution error during bean creation) — **Unverified** exact failure timing but `${REACT_WEBSITE_URL}` is resolved eagerly in `@Value` fields.
  - `backend/compose.yaml` only defines MySQL with database `mydatabase`, user `myuser`, password `secret`, while app expects `twitter`, `root`/`root`; no app service; cannot run stack as-is.
  - No frontend Dockerfile; no CI/CD workflow files; no migration tool (Flyway/Liquibase); schema applied manually; broken trigger script.
  - Dockerfile runs `./mvnw clean package -DskipTests` without `chmod`/wrapper permissions handling (depends on git file mode; on Windows checkout may lack executable bit — **Unverified** in target build env); uses Java 17 consistent with pom.
  - Logging DEBUG in default properties; actuator/springdoc exposed only via authenticated requests without documentation.
- **What was done:** README now documents `REACT_WEBSITE_URL`, both database options (MySQL and NeonDB/PostgreSQL), and the correct SQL script order/folders. SQL scripts split into `sql-scripts/mysql/` and `sql-scripts/neon/`; MySQL notification pruning script replaced with a working procedure/event (see section 0).
- **Still open:** Datasource credentials remain hardcoded; `backend/compose.yaml` still mismatches app database/credentials and has no app service; no frontend Dockerfile, CI/CD, or migration tool; DEBUG logging remains; Dockerfile wrapper permissions unverified.
- **Why it matters:** New developers still face DB credential edits and compose mismatch; no reproducible deployments; credentials in source; environment drift.
- **Recommended solution:** Externalize DB creds via env variables (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD` with MySQL/Postgres profiles), fix compose, add Flyway/Liquibase migrations (including indexes/FKs/trigger/event), add frontend Dockerfile/nginx config and CI workflow running backend tests + frontend lint/build. Restrict DEBUG logging to dev profile.
- **Expected benefits:** Reliable local/prod setup, safer secrets handling, automated quality checks.
- **Potential regression risks:** Changing env var names breaks existing deployment scripts; coordinate docs and deployment configs. Migrations must baseline existing databases.

<a id="c-29"></a>

### C-29 — `UserPrincipal` hardcodes `ROLE_USER` authority regardless of assigned role
- **Severity:** Low
- **Category:** Security / Authorization design
- **Relevant files/classes:** `authentication/internal/entity/UserPrincipal.java`, `authentication/internal/service/CustomUserDetailsService.java`, `sql-scripts/mysql/create-authentication-table.sql` / `sql-scripts/neon/create-authentication-table.sql` (`ROLE_ADMIN` seeded)
- **Actual problem:** `UserPrincipal` builds authorities from a constant `ROLE_USER`; roles assigned in DB (including `ROLE_ADMIN`) are ignored. `User` eagerly loads `Role`. No admin functionality exists yet.
- **Why it matters:** Future role-based authorization would behave incorrectly; misleading role data model.
- **Recommended solution:** Map `user.getRole().getRoleName()` to `SimpleGrantedAuthority` (support null/default carefully), or remove unused `ROLE_ADMIN` seed/role complexity.
- **Expected benefits:** Correct future RBAC foundation.
- **Potential regression risks:** Must ensure every user has non-null role at login, or handle null without breaking existing users; currently addUser sets ROLE_USER, but existing rows might lack mapping.

<a id="c-30"></a>

### C-30 — Unbounded in-memory operations and entity serialization risks
- **Severity:** Medium
- **Category:** Performance / Memory and serialization
- **Relevant files/classes:** `UserServiceImpl#getSuggestionsForFollowers` (loads all users), `LikeServiceImpl#getLikedPostEntityByUserId`, `BookmarkController#getPostEntityBasedOnBookmarks`, `PostController#getPostIDs`/`PostServiceImpl#getPostIds`, `PostEntity` serialized directly with `@OneToMany` likes/bookmarks `@JsonIgnore` (avoids recursion for those) and `mediaList` `@JsonManagedReference`, `LikeEntity`/`BookmarkEntity` serialize `PostEntity` with lazy loading (open-in-view), `MediaServiceImpl#uploadFile` (`getBytes()`)
- **Actual problem:** Several read paths load all rows for a user/table without pagination; direct entity serialization can trigger lazy loads during JSON serialization and expose internal fields; `PostController#addPost` mutates incoming entity's media parent references before save. Stack overflow is avoided by `@JsonIgnore`/`@ToString.Exclude`/`@EqualsAndHashCode.Exclude` choices, but this is fragile as entities evolve.
- **Why it matters:** Memory spikes/GC pressure on large datasets; accidental cycles/500s if Jackson annotations are dropped; response shape couples API to JPA schema.
- **Recommended solution:** Paginate large lists, use DTO projections for all REST responses, avoid returning JPA entities; use `@JsonIgnoreProperties`/explicit DTOs; keep uploads streaming/chunked if needed.
- **Expected benefits:** Bounded memory, stable API contract, no lazy-load serialization surprises.
- **Potential regression risks:** Frontend type/field mismatches when moving to DTOs; verify field names exactly.

---

## 2. Potential risks (require runtime verification or design decision)

<a id="p-01"></a>

### P-01 — Modularity test failure is inferred, not executed
- **Severity:** High if confirmed
- **Category:** Testing / Architecture
- **Files:** `backend/src/test/java/com/social/twitter/ModularityTest.java`, all boundary-violating imports in [C-03](#c-03)
- **Risk:** `ApplicationModules.verify()` likely fails on internal cross-module references and the `authentication` ↔ `orchestration` cycle. The test needs MySQL? `ApplicationModules.of(...)` typically inspects bytecode and can run without booting; however running `mvnw test` would also execute `TwitterApplicationTests` requiring MySQL/env (`REACT_WEBSITE_URL`, Cloudinary placeholders) unless skipped/configured. **Unverified** until run.
- **Recommended action:** Run `mvnw -Dtest=ModularityTests test` in a prepared environment, capture exact violations, fix per [C-03](#c-03) before enabling CI gate.

<a id="p-02"></a>

### P-02 — WebSocket handshake authentication and delivery unverified
- **Severity:** High if confirmed
- **Category:** WebSocket / Security
- **Risk:** Browser WebSocket handshake needs the authenticated `HttpSession`/`JSESSIONID` cookie; cookie `Secure`+`SameSite=None` and cross-origin WebSocket behavior need runtime check. `AuthenticationPrincipalArgumentResolver` is registered but no `@MessageMapping` handlers exist. Confirm no inbound STOMP authorization and whether unauthenticated clients can connect to `/ws`. The C-11 principal/destination key mismatch was fixed; actual browser delivery and handshake behavior remain **Unverified** until tested locally.
- **Recommended action:** Add STOMP integration tests with Spring's `WebSocketStompClient`, verify handshake with session, add channel security interceptors if inbound messages/subscriptions are allowed.

<a id="p-03"></a>

### P-03 — `joined_date` mapping behavior
- **Severity:** Low
- **Category:** Database / Mapping
- **Files:** `authentication/internal/entity/User.java`, `create-authentication-table.sql`
- **Risk:** DB `joined_date` is `TIMESTAMP DEFAULT CURRENT_TIMESTAMP` while Java field is `LocalDate` with `insertable=false, updatable=false`. Hibernate conversion may truncate/time-zone shift; MySQL driver behavior for `LocalDate` + `TIMESTAMP` may require `hibernate.jdbc.time_zone` interplay. **Unverified** at runtime.
- **Recommended action:** Prefer `DATE` column + `LocalDate`, or `Instant`/`LocalDateTime` + `TIMESTAMP`; test round-trip under configured UTC.

<a id="p-04"></a>

### P-04 — Open Session in View masks lazy-loading bugs
- **Severity:** Medium
- **Category:** Performance / Transaction
- **Risk:** Default `spring.jpa.open-in-view=true` keeps persistence context open during JSON serialization, so lazy relations work in controllers but cause N+1 and make transaction-boundary refactors ([C-10](#c-10)) risk `LazyInitializationException`. **Unverified** whether disabling would break endpoints; many entity-returning endpoints likely rely on it.
- **Recommended action:** Migrate responses to DTOs/fetch plans first, then set `spring.jpa.open-in-view=false` and test.

<a id="p-05"></a>

### P-05 — Frontend optimistic/error state and 401 handling
- **Severity:** Medium
- **Category:** Frontend reliability
- **Files:** `frontend/src/api/service/*`, `AuthContext.tsx`, `PostCard.tsx`, etc.
- **Risk:** Service wrappers often swallow errors or return `undefined`; no axios interceptor redirects to `/auth` on 401/403. Session expiry mid-use can cause silent failures or broken UI. Many components rely on `result.data` existing. **Unverified** exact user-visible behavior until tested in browser.
- **Recommended action:** Add axios interceptors for error normalization/redirect, surface mutation errors via toasts, add error boundaries.

<a id="p-06"></a>

### P-06 — Test/build environment requirements
- **Severity:** Low
- **Category:** Testing / Deployment
- **Risk:** `mvnw test` likely fails in clean environments due to missing `REACT_WEBSITE_URL`/Cloudinary env placeholders and MySQL connection in `TwitterApplicationTests`. Docker build copies `mvnw` without ensuring executable permission; frontend build requires `.env`? `VITE_*` missing yields `undefined` base URL at runtime rather than build failure. **Unverified** on target platforms.
- **Recommended action:** Provide test profile with mocked/embedded datasource and test properties, document env files, verify Docker build on Linux.

<a id="p-07"></a>

### P-07 — Generic type/JSON serialization cycles when entities change
- **Severity:** Low
- **Category:** Maintainability
- **Risk:** Bidirectional entity relationships are controlled by Jackson annotations (`@JsonManagedReference`/`@JsonBackReference` on `PostEntity`/`PostMediaEntity`, `@JsonIgnore` on likes/bookmarks, `@JsonIgnoreProperties` on `LikeEntity`/`BookmarkEntity` sides). Any new field/collection or removal of an annotation can introduce infinite recursion or lazy-loading errors. **Unverified** until entity changes are tested.
- **Recommended action:** Move API boundaries to DTOs ([C-30](#c-30)).

---

## 3. Optional improvements

<a id="o-01"></a>

### O-01 — Replace entity-accepting/returning endpoints with request/response DTOs and Bean Validation
- Improves API stability, security (no mass assignment), and documentation. Use `@Valid` DTOs, mapstruct/manual mappers, and return DTOs consistently.

<a id="o-02"></a>

### O-02 — Adopt Spring Modulith events for decoupling notifications
- Replace direct `NotificationService` calls from `posts`, `likes`, `connections` with domain events (`@DomainEvents`/`ApplicationEventPublisher`) and `@ApplicationModuleListener` (optionally transactional outbox via `spring-modulith-events-jpa`). Removes synchronous coupling and enables module-level verification without notification dependency. Caveat: current `pom` includes starter-core/jpa but event externalization configuration is absent; add dependency/config intentionally.

<a id="o-03"></a>

### O-03 — Introduce database migrations (Flyway/Liquibase)
- Version schema changes, fix indexes/FKs/trigger/enums through migrations rather than manual scripts; baseline existing database.

<a id="o-04"></a>

### O-04 — CI/CD and quality gates
- Add GitHub Actions (or equivalent): backend `mvn verify` (with Testcontainers MySQL), frontend `npm ci && npm run lint && npm run build` (+ tests once added), Modulith verification, dependency/security scanning.

<a id="o-05"></a>

### O-05 — Frontend performance cleanup
- Centralize query keys/invalidation, batch or hydrate timeline/post responses, replace per-card count queries with embedded counts, set sensible `staleTime`, memoize IntersectionObserver, and lazy-load heavy dialogs (Giphy/emoji/editor).

<a id="o-06"></a>

### O-06 — Observability and operations
- Configure Actuator health/info exposure explicitly (protected or permitted appropriately), use structured logging with levels per profile, metrics for slow queries/WebSocket connections, set connection pool/timeouts, and document `/v3/api-docs` access if springdoc is kept.

---

## 4. Five most important engineering issues

1. **[C-01](#c-01) — Missing authorization/ownership checks** across write endpoints (Critical). Direct horizontal privilege escalation; blocks safe production use.
2. **[C-03](#c-03) — Modulith boundary violations and authentication ↔ orchestration cycle** (High). Violates the architecture premise and likely fails the existing `ModularityTests`; blocks safe evolution.
3. **[C-05](#c-05) — Timeline is global and ignores follow graph/visibility** (High). Core product feature ("personalized timeline") does not exist as advertised; privacy flags are ignored.
4. **[C-10](#c-10) — Non-transactional multi-step writes** (High), together with the concrete data-corruption bug **[C-09](#c-09)** (broken media delete contract; the C-04 unfollow contract was fixed in this revision). These cause lost/inconsistent data and visibly broken features.
5. **[C-17](#c-17) — Weak/absent server-side input validation and entity over-posting** (High). Client-supplied entities and unvalidated fields reach persistence, enabling tampering and inconsistent data.

## 5. Recommended remediation order

1. **Stop active exposure and privilege escalation first:** [C-01](#c-01) (server-derived actor identity + ownership checks on all mutations). C-02 (DTO responses and `@JsonIgnore` password) was resolved in this revision. Add regression tests for cross-user write attempts.
2. **Fix broken user-facing contracts quickly:** [C-09](#c-09) (media delete param) — small, low-risk change with clear expected behavior. (C-04 unfollow URL, C-06 connection cleanup on account deletion, and C-07 followee/suggestion logic were fixed in earlier revisions; remaining items in this group are open.)
3. **Establish data integrity:** [C-10](#c-10) transactions, [C-21](#c-21) race/duplicate handling, [C-13](#c-13) indexes/FKs, [C-20](#c-20) schema/entity alignment, and [C-12](#c-12) N+1 fixes. Introduce Flyway/Liquibase migrations ([O-03](#o-03)/[C-28](#c-28) part) alongside schema changes.
4. **Rework module boundaries:** [C-03](#c-03) (move cross-internal references behind public APIs/DTOs, remove orchestration↔authentication cycle), then make `ModularityTests` pass and add it to CI ([C-27](#c-27)/[O-04](#o-04)).
5. **Fix security hardening and remaining real-time behavior:** WebSocket handshake/delivery verification and message security ([P-02](#p-02); C-11 principal/destination key mismatch was fixed in this revision), [C-14](#c-14) CSRF, [C-15](#c-15) session rotation, [C-16](#c-16) profile-specific cookie settings, [C-17](#c-17) validation/DTOs, [C-18](#c-18) upload validation, [C-19](#c-19) credential transport/logging.
6. **Implement missing product behavior:** [C-05](#c-05) personalized/visibility-aware timeline, then frontend/backend performance work [C-26](#c-26)/[O-05](#o-05), consistent errors [C-22](#c-22), and broad test coverage [C-27](#c-27).

Suggested order rationale: items 1–2 remove active security exposure and restore visibly broken features with small diffs; 3–4 stabilize persistence and the architectural foundation before larger refactors; 5 hardens attack surface; 6 adds missing behavior and operational maturity once the foundation is safe. Each step should include tests ([C-27](#c-27)) before proceeding.
