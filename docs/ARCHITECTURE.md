# Architecture

This document describes the actual internal architecture of the application as implemented in the repository. It focuses on runtime behavior, module boundaries, data flow, and known deviations from the intended modular monolith design. Items that could not be verified without a running database/browser are marked **Unverified**.

## 1. Overall system architecture

```mermaid
flowchart LR
    subgraph Browser["Browser (React 19 + TypeScript + Vite)"]
        UI["Pages & Components"]
        RQ["TanStack Query"]
        AX["axios (withCredentials)"]
        WS["stompjs over native WebSocket"]
        UI --> RQ --> AX
        UI --> WS
    end

    subgraph Backend["Spring Boot 4.0.6 modular monolith (:8080)"]
        SEC["Spring Security filter chain\nCORS / session cookie / CSRF disabled"]
        REST["REST controllers\n(auth, user, connection, media, notification,\npost, quote, like, bookmark, timeline)"]
        MOD["Domain services & repositories\nSpring Data JPA"]
        STOMP["Spring WebSocket/STOMP\n/ws endpoint, simple broker /user"]
        ORCH["OrchestrationService"]
        SEC --> REST --> MOD
        ORCH --> MOD
        REST -. "NotificationServiceImpl\nSimpMessagingTemplate" .-> STOMP
    end

    DB[("MySQL\ntwitter schema\n(manual sql-scripts)")]
    CLOUD[("Cloudinary\nmedia uploads")]
    GIPHY[("Giphy API\nfrontend only")]

    AX -- "HTTP JSON, JSESSIONID cookie" --> SEC
    WS -- "WebSocket /ws, STOMP subscribe\n/user/notification" --> STOMP
    MOD --> DB
    MOD --> CLOUD
    UI --> GIPHY
```

- Single backend deployment unit; no inter-service HTTP calls.
- Frontend is a separate SPA served by Vite (dev) or a static host that supports SPA fallback (`frontend/public/_redirects`).
- Stateful sessions are maintained by Spring Security using server-side `HttpSession` and the `JSESSIONID` cookie.

## 2. Modular monolith design and module boundaries

Spring Modulith detects modules from the package structure under `com.social.twitter`:

| Module | Base package | Named interfaces | Notes |
|---|---|---|---|
| authentication | `authentication` | default (public root package) | Public API: `UserService`, `RoleService`; `internal` holds web/security/entities |
| connections | `connections` | default | `ConnectionService`; `internal` holds controller/dto/entity/repository/service |
| media | `media` | default | `MediaService`; `internal` holds Cloudinary config/controller/service |
| notification | `notification` | default | `NotificationService`; `internal` holds controller/entity/enums/repository/service/websocket |
| orchestration | `orchestration` | default | `OrchestrationService`; implementation under `orchestration.service` (no `internal` package) |
| posting | `posting` (nested modules) | `posting::posts`, `posting::likes`, `posting::bookmarks`, `posting::dto` | Parent package has submodules `posts`, `likes`, `bookmarks`. Named interfaces declared in `package-info.java` |
| timeline | `timeline` | none | `@ApplicationModule(allowedDependencies = {"posting::posts", "authentication", "connections", "posting::dto"})` in `timeline/package-info.java` |

### Declared dependency rules

Only `timeline` has an explicit `@ApplicationModule(allowedDependencies = ...)` declaration. No other module declares allowed dependencies or `allowedDependencies` in `package-info.java`. The named interfaces are:

- `posting/posts/package-info.java`: `@NamedInterface("posts")` on `com.social.twitter.posting.posts`
- `posting/posts/dto/package-info.java`: `@NamedInterface("dto")` on `com.social.twitter.posting.posts.dto`
- `posting/likes/package-info.java`: `@NamedInterface("likes")` on `com.social.twitter.posting.likes`
- `posting/bookmarks/package-info.java`: `@NamedInterface("bookmarks")` on `com.social.twitter.posting.bookmarks`

### Actual module dependencies (from source inspection)

```mermaid
flowchart TD
    timeline["timeline"]
    auth["authentication"]
    orch["orchestration"]
    conn["connections"]
    notif["notification"]
    posts["posting.posts"]
    likes["posting.likes"]
    bookmarks["posting.bookmarks"]
    media["media"]

    timeline --> posts
    timeline --> auth
    timeline --> conn
    auth --> orch
    orch --> auth
    orch --> likes
    orch --> bookmarks
    orch --> conn
    conn --> notif
    posts --> auth
    posts --> media
    posts --> notif
    likes --> notif
    likes --> posts
    bookmarks --> posts
    posts --> likes
    posts --> bookmarks

    classDef violation stroke:#d33,stroke-width:2px,stroke-dasharray: 5 5;
    class auth,orch,posts,likes,bookmarks violation;
```

Legend: all arrows are compile-time/runtime dependencies (">" means "depends on"). Highlighted (red dashed) modules participate in boundary violations or cycles:

- `authentication` ↔ `orchestration`: `authentication.internal.controller.UserController` → `orchestration.OrchestrationService`. The unused `UserService` injection in `OrchestrationServiceImpl` was removed, but the internal controller still depends on orchestration.
- `posting` submodule leaks:
  - `posting.likes.LikeServiceImpl` imports `posting.posts.internal.entity.PostEntity` and `posting.posts.internal.repository.PostRepository`.
  - `posting.likes.LikeEntity` imports `posting.posts.internal.entity.PostEntity`.
  - `posting.bookmarks.BookmarkEntity` imports `posting.posts.internal.entity.PostEntity`.
  - `posting.posts.PostEntity` imports `posting.likes.internal.entity.LikeEntity` and `posting.bookmarks.internal.entity.BookmarkEntity`.
  - `posting.bookmarks.BookmarkController` imports `posting.posts.internal.entity.PostEntity`.
  - `like`/`bookmarks` → `posts` edges represent those entity imports; `posts` → `likes`/`bookmarks` edges represent `PostEntity`'s `@OneToMany` mappings to `LikeEntity`/`BookmarkEntity`.
- `connections` → `notification` is via the public `NotificationService` interface (allowed pattern; not marked violation).
- `posting.posts` → `authentication.UserService`, `media.MediaService`, `notification.NotificationService` all use public interfaces.
- `timeline` → `connections.ConnectionService`, `posting.posts.PostService`, `authentication.UserService`, `posting.posts.dto` matches its `allowedDependencies` declaration.
- `media` has no dependency on other modules; its only caller is `posting.posts.PostServiceImpl` via `MediaService`.
- No Spring application events (`@DomainEvents`, `@ApplicationModuleListener`, event publication registry config) are used. All cross-module communication is synchronous direct method calls through injected public interfaces (plus the leaked internal JPA repositories/entities noted above).

## 3. Module responsibilities and important classes

### authentication

| Class | Responsibility |
|---|---|
| `authentication.internal.config.SecurityConfig` | Defines `BCryptPasswordEncoder`, `AuthenticationManager`, `DaoAuthenticationProvider` using `CustomUserDetailsService`, CORS configuration from `twitter.frontend-url`, statelessness disabled via `SessionCreationPolicy.IF_REQUIRED`, CSRF disabled, logout handler, URL authorization rules |
| `authentication.internal.controller.AuthController` | `/auth/register`, `/auth/login`, `/auth/validate`; manual `SecurityContext` persistence into `HttpSession` on login; password regex validation |
| `authentication.internal.controller.UserController` | `/user/*` profile, session identity, availability, settings, account deletion endpoints. `POST /user/deleteAccount` accepts JSON `{ "password": "..." }`, derives the actor from the authenticated `AuthenticatedUser` principal, verifies the password before mutation, calls transactional `UserService#deleteUserAccount`, then invalidates the session/security context |
| `authentication.internal.controller.MiscController` | Public `GET /misc` health-ish endpoint returning `"OK"` |
| `authentication.internal.service.CustomUserDetailsService` | Loads `User` by username, returns `UserPrincipal` |
| `authentication.internal.service.UserServiceImpl` | User CRUD, BCrypt encoding on registration, defaults (role `ROLE_USER`, enabled, joined date), suggestions (all users minus supplied list, shuffled, limit 4), search; transactional `deleteUserAccount` runs cleanup orchestration, deletes `users_roles` link rows, then deletes the user |
| `authentication.internal.service.RoleServiceImpl` | Lookup `Role` by name |
| `authentication.internal.entity.User` | JPA entity for `users`, eager `@OneToOne` `Role` via `users_roles`, field constraints; password stored hashed; `joinedDate` DB-managed (`insertable=false, updatable=false`) |
| `UserPrincipal` | Implements `UserDetails` and public `AuthenticatedUser`; HTTP username = user.username, password = stored hash, authorities = `ROLE_USER` always; `getUserId()` exposes immutable numeric ID for WebSocket principal naming |
| `UserDTO`, `UserToDtoMapper` | Public user projection returned by all `/user/*` endpoints that expose user data |
| `UpdatedUser`, `RegistrationRequest`, `LoginRequest` | Request payloads (no Bean Validation annotations on DTOs; `RegistrationRequest` used with `@Valid` but has no annotations — validation is `AuthController.validateAccount`) |

### connections

| Class | Responsibility |
|---|---|
| `ConnectionController` | `/connection` add/delete/get relationships |
| `ConnectionServiceImpl` | CRUD on `ConnectionRepository`; follow creates notification; computes follower/followee sets; transactional bulk delete for both follower and followee rows on account deletion |
| `ConnectionEntity` | `connections(connection_id, follower_id, followee_id)` |
| `FollowerFolloweeDTO` | `followerList` and `followeeList` of `ConnectionEntity` |

### media

| Class | Responsibility |
|---|---|
| `CloudinaryConfig` | Creates a `Cloudinary` bean from `cloudinary.cloud_name`, `cloudinary.api_key`, `cloudinary.api_secret` |
| `MediaController` | `/media/uploadMedia` accepts multipart `media`; `/media/deleteMedia` accepts `@RequestParam imageUrl` |
| `MediaServiceImpl` | Upload via `cloudinary.uploader().upload(bytes, {public_id: UUID, resource_type: auto})`, returns `url`; delete extracts public ID between `/upload/` and extension and calls `destroy` |

### notification

| Class | Responsibility |
|---|---|
| `NotificationController` | `/notifications` CRUD/list/count/read endpoints. Any authenticated user can call `sendNotification`, mark/delete any notification by ID |
| `NotificationServiceImpl` | Constructs `NotificationEntity` with status `UNREAD`, current time, persisted and sent through `SimpMessagingTemplate`; typed creation methods for `MENTION`, `QUOTE`, `LIKE`, `REPLY`, `FOLLOW` |
| `NotificationEntity` | `notifications` table fields; several fields are `public`; Lombok `@Data`; `notificationTime` is `java.sql.Timestamp` |
| `NotificationRepository` | `findByNotifiedUserIdOrderByNotificationTimeDesc`, `countByNotifiedUserIdAndNotificationStatus` |
| `WebSocketConfig` | `@EnableWebSocketMessageBroker`, simple broker on `/user`, app destination prefix `/app`, user destination prefix `/user`, STOMP endpoint `/ws` with allowed origin `twitter.frontend-url`, custom `UserIdHandshakeHandler` (principal name is numeric `userId` from `AuthenticatedUser`), JSON converter, `AuthenticationPrincipalArgumentResolver` |

### posting.posts

| Class | Responsibility |
|---|---|
| `PostController` | `/post` endpoints; injects `PostService` and `PostMediaService`. No delete-all-posts-for-user endpoint; account deletion preserves posts/replies/quotes/media |
| `QuoteRetweetController` | `/quote/getQuotedCount`, `/quote/getQuotedPosts` |
| `PostServiceImpl` | `addPost` persists and triggers notifications (mentions parsed by splitting on spaces, quote notification, reply notification); user post queries; `deletePostByPostId` deletes Cloudinary media for URLs containing `res.cloudinary`, deletes `post_media` rows and post; timeline query page of all posts sorted `createdAt desc`; search by text; quote/reply queries |
| `PostMediaServiceImpl` | Post media persistence helpers (used by `/post/addMedia`) |
| `PostEntity` | `posts` row; enums `PostTypeEnum`, `PostVisibilityEnum`; `@CreationTimestamp`/`@UpdateTimestamp`; `@OneToMany` media/likes/bookmarks with cascade + orphan removal; likes/bookmarks `@JsonIgnore`; media `@JsonManagedReference` |
| `PostMediaEntity` | `post_media` row; `@ManyToOne` `postEntity` with `@JsonBackReference` |
| `NewPostMediaEntity` | Request body wrapper used by `/post/addMedia` |
| `PostRepository` | Derived queries and JPQL `countQuotes`; `findAllByOrderByCreatedAtDesc(Pageable)` |
| `PostMapper` / `PostDTO` / `PostMediaDTO` | Map `PostEntity` and its media list to DTOs for `/timeline/generate` |

### posting.likes

| Class | Responsibility |
|---|---|
| `LikeController` | `/like` endpoints; count implemented as loading all rows and calling `.size()`; delete loads by post+user then deletes; trusts client-provided IDs |
| `LikeServiceImpl` | Saves a `LikeEntity` (trusting supplied `likedPost` and `likedByUserId`), creates like notification when `likedByUserId != likedPost.userId`; fetches likes; `getLikedPostEntityByUserId` loops over likes and re-queries each post (N+1); transactional bulk account-deletion delete via `LikeRepository#deleteAllByUserId` propagates failures |
| `LikeEntity` | `likes` with unique `(liked_by_user_id, liked_post_id)`, lazy `@ManyToOne` to `PostEntity`, `likedAt` timestamp |

### posting.bookmarks

| Class | Responsibility |
|---|---|
| `BookmarkController` | `/bookmark` endpoints; count loads all rows; `getPostEntityBasedOnBookmarks` loops bookmarks and calls `PostService#findPostByPostId` per bookmark (N+1) |
| `BookmarkServiceImpl` | Add/remove/list bookmarks; transactional bulk account-deletion delete via `BookmarkRepository#deleteAllByUserId` propagates failures |
| `BookmarkEntity` | `bookmarks` with unique `(bookmarked_by_user_id, bookmarked_post_id)`, lazy `@ManyToOne` to `PostEntity`, `bookmarkedAt` timestamp |

### timeline

| Class | Responsibility |
|---|---|
| `TimelineController` | `/timeline/generate` calls `PostService#getPostsForTimeline(page, size)` directly; `/timeline/generateFollowSuggestions` calls `TimelineService#getFollowees` then `UserService#getSuggestionsForFollowers`; `/timeline/getSearchResult` combines `getUserSearchResult` and `getPostResults` into `SearchResult` |
| `TimelineService` | `getFollowees` calls `ConnectionService#getUserFollowees` |
| `SearchResult` | Holds `List<Long> users` and `List<Long> posts` |

### orchestration

| Class | Responsibility |
|---|---|
| `OrchestrationService` | Declares `deleteUserAccountAndLikesAndConnections(Long userId)` |
| `OrchestrationServiceImpl` | `@Transactional`; calls likes, bookmarks, and connections bulk-delete methods and lets failures propagate |

## 4. Request lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser (axios)
    participant F as Spring Security filter chain
    participant S as HttpSession
    participant C as Controller
    participant Svc as Service impl
    participant R as Spring Data repository
    participant DB as MySQL

    B->>F: HTTP request (Cookie: JSESSIONID)
    F->>S: Load SecurityContext if session exists
    alt protected endpoint without session
        F-->>B: 401/403 (Spring Security default)
    else permitted endpoint or authenticated
        F->>C: Dispatch request
        C->>C: Deserialize request body/params, @Valid where present
        C->>Svc: Call service method
        Svc->>R: Repository method
        R->>DB: SQL query
        DB-->>R: Result
        R-->>Svc: Entity(s)
        Svc-->>C: Entity / DTO / String
        C-->>B: JSON response (200 unless exception/ResponseEntity)
    end
```

Notes:

- Error handling is inconsistent: some endpoints catch `Exception` and return `"failure"`/`null` with HTTP 200; others let exceptions propagate (400/500). `AuthController#login` returns plain strings `"success"` or `"failure: ..."`.
- CORS: `SecurityConfig#corsConfigurationSource` allows exactly one origin (`twitter.frontend-url`), methods GET/POST/PUT/DELETE, credentials true, all headers. `OPTIONS /**` permitted.
- No `@ControllerAdvice`/global exception handler exists.

## 5. Authentication and session lifecycle

### Registration

1. `POST /auth/register` with `RegistrationRequest(username, email, password, name)`.
2. `AuthController` calls `validateAccount(request)`: checks `userService.getUserByEmail` and `getUserByUsername` for duplicates (409), then `validatePassword` against regex requiring 8–20 chars with digit, lowercase, uppercase, and one of `@#$%^&-+=()`, no spaces (400). It is also exposed as `POST /auth/validate`, but **not permitted** in `SecurityConfig` (requires an authenticated session).
3. `UserServiceImpl#addUser` creates `User`, BCrypt-encodes password, sets enabled true, joined date to system local date, assigns role from `roleRepository.findByRoleName("ROLE_USER")`, saves.
4. Returns plain `"success"`.

### Login

```mermaid
sequenceDiagram
    autonumber
    participant FE as LoginPage
    participant AC as AuthController
    participant AM as AuthenticationManager / DaoAuthenticationProvider
    participant CU as CustomUserDetailsService
    participant US as UserRepository
    participant SES as HttpSession

    FE->>AC: POST /auth/login {username, password}
    AC->>AM: authenticate(UsernamePasswordAuthenticationToken)
    AM->>CU: loadUserByUsername
    CU->>US: findByUsername
    US-->>CU: User
    CU-->>AM: UserPrincipal
    AM->>AM: BCrypt match
    alt credentials valid
        AC->>AC: create empty SecurityContext + set Authentication
        AC->>SES: request.getSession(true); setAttribute(SPRING_SECURITY_CONTEXT, context)
        AC-->>FE: 200 "success"
        FE->>FE: GET /user/{username}; setSession({user, isLoggedIn:true})
    else invalid
        AC-->>FE: 200 "failure: Invalid username or password"
    end
```

- Session fixation protection is not explicitly applied because login is implemented manually in the controller rather than through Spring Security's authentication filter; existing session is reused (`getSession(true)`).
- Session cookie flags in `application.properties`: `same-site=none`, `secure=true` (requires HTTPS in browsers; local HTTP behavior is **Unverified**).
- No `maximumSessions`, session timeout, or concurrent session control configured (Spring Boot defaults apply).

### Session restoration and logout

- Frontend reload: `AuthContext` calls `GET /user/me` with credentials. `UserController#getCurrentUser` reads `SecurityContextHolder`, takes `authentication.getName()` (username), loads user from DB, returns `UserDTO`.
- Logout: frontend `handleLogout` calls `POST /auth/logout`; Spring Security `logout` config invalidates session, deletes `JSESSIONID`, returns 200 through custom success handler. Frontend then disconnects socket and clears session state.

### Authorization

- URL-level only: all requests except the permit-all list require authentication (`anyRequest().authenticated()`).
- No method security (`@EnableMethodSecurity` / `@PreAuthorize`) and no ownership checks inside controllers/services. Any authenticated user can invoke any endpoint with arbitrary IDs.

## 6. Post creation lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant UI as PostingArea / PostModal
    participant MS as MediaController /media
    participant MC as Cloudinary
    participant PC as PostController /post/addPost
    participant PS as PostServiceImpl
    participant PR as PostRepository
    participant NS as NotificationService
    participant WS as SimpMessagingTemplate
    participant DB as MySQL

    UI->>UI: Collect text + up to 4 attachments (file or Giphy URL)
    loop each attachment
        UI->>MS: POST /media/uploadMedia (multipart "media")
        MS->>MC: upload bytes (resource_type auto, UUID public_id)
        MC-->>MS: secure/url
        MS-->>UI: URL string
    end
    UI->>PC: POST /post/addPost (PostEntity JSON with mediaList, userId, postType, visibility, quotedPostId/replyToPostId)
    PC->>PC: for each media: media.setPostEntity(postEntity)
    PC->>PS: addPost(postEntity)
    PS->>PR: save(postEntity)
    PR->>DB: INSERT posts (+ cascade INSERT post_media)
    PS->>PS: split postText by spaces, parse @mentions (regex ^[A-Za-z0-9_\\p{So}\\p{Cn}\\p{L}\\p{M}]+$)
    loop mentioned usernames
        PS->>PS: userService.getUserIdByUsername(username)
        alt found and not self
            PS->>NS: createMentionNotification(mentionedId, authorId, postId)
            NS->>DB: INSERT notification
            NS->>WS: convertAndSendToUser(notifiedUserId, "/notification", saved)
        end
    end
    alt quotedPostId present and original author != author
        PS->>PR: findById(quotedPostId)
        PS->>NS: createQuoteNotification(...)
    end
    alt replyToPostId present and original author != author
        PS->>PR: findById(replyToPostId)
        PS->>NS: createReplyNotification(...)
    end
    PS-->>PC: saved PostEntity
    PC-->>UI: 200 saved entity
```

- Frontend flow is in `frontend/src/components/posts/PostingArea.tsx` and `PostModal.tsx`: attachments are uploaded sequentially first, then a single `/post/addPost` request carries media URLs. `PostingArea` always uses `ORIGINAL` and visibility `PUBLIC`; `PostModal` sets `REPLY`/`QUOTE`/`ORIGINAL`.
- `@CreationTimestamp` and `@UpdateTimestamp` override any client-supplied timestamps on persist.
- `PostController#addPost` iterates `postEntity.getMediaList()`; entity field initializes to a new `ArrayList`, so an omitted property remains empty. Explicit `null` in JSON would cause an NPE (**Unverified** whether Jackson sets null for missing property; default constructor initializer normally applies).
- No authorization check ties `postEntity.userId` to the authenticated user.
- The save is not annotated `@Transactional` at the service or controller; the repository `save` runs in its own transaction. Mention/quote/reply notification writes happen after the post insert and are separate transactions; failures in quote/reply notifications propagate (mention notifications are caught and logged per mention).
- Media deletion on post delete: `PostServiceImpl#deletePostByPostId` loads `postRepository.findById(postId).get()`, loops media, calls `mediaService.deleteFile(url)` only when the URL contains `res.cloudinary`, catches per-file errors, deletes media rows, deletes the post. No ownership check; exceptions are caught and `"failure"` returned.

## 7. Like and bookmark lifecycle

### Like

```mermaid
sequenceDiagram
    autonumber
    participant PCard as PostCard
    participant LC as LikeController
    participant LS as LikeServiceImpl
    participant LR as LikeRepository
    participant NS as NotificationService
    participant DB as MySQL

    alt add like
        PCard->>LC: POST /like/addLike (LikeEntity with likedPost full object, likedByUserId)
        LC->>LS: saveLikeEntity(likeEntity)
        LS->>LR: save(likeEntity)
        LR->>DB: INSERT likes (unique liked_by + liked_post)
        LS->>LS: if likedByUserId != likedPost.userId
        LS->>NS: createLikeNotification(post.authorId, likerId, postId)
        NS->>DB: INSERT notification
        LS-->>PCard: saved like
    else remove like
        PCard->>LC: POST /like/deleteLikeEntity?likedPostId&likedByUserId
        LC->>LS: getLikeEntityByLikedPostIdAndLikedByUserId(...)
        LC->>LS: deleteByLikeEntity(likeEntity)
        LS->>LR: delete(entity)
    end
```

- The backend trusts the client-supplied `likedPost` object and `likedByUserId`. Duplicate likes hit the DB unique constraint; there is no idempotent toggle endpoint. No ownership check that caller is `likedByUserId`.
- Counting (`GET /like/getPostLikesCount`) loads all `LikeEntity` rows for the post and returns `.size()` instead of using `countBy...`.
- `/like/getLikedPosts` loads likes by user, then for each like calls `postRepository.findByPostId(...)` (N+1).
- Frontend `PostCard` computes liked state from the user's all-likes list fetched on HomePage (`useGetPostLikesByUser`) and calls `addLike`/`deleteLikeEntity` accordingly.

### Bookmark

```mermaid
sequenceDiagram
    autonumber
    participant PCard as PostCard
    participant BC as BookmarkController
    participant BS as BookmarkServiceImpl
    participant BR as BookmarkRepository
    participant DB as MySQL

    alt add bookmark
        PCard->>BC: POST /bookmark/addBookmark (BookmarkEntity with bookmarkedPost, bookmarkedByUserId)
        BC->>BS: addBookmark(bookmarkEntity)
        BS->>BR: save(entity)
        BR->>DB: INSERT bookmarks (unique user + post)
        BS-->>PCard: saved bookmark
    else remove bookmark
        PCard->>BC: POST /bookmark/removeBookmark?bookmarkedByUserId&bookmarkedPostId
        BC->>BS: removeBookmark(userId, postId)
        BS->>BR: findByBookmarkedPost_PostIdAndBookmarkedByUserId
        BS->>BR: delete(entity)
    end
```

- No notification is generated for bookmarks. No ownership check. Count endpoint loads rows and returns `.size()`. `getPostEntityBasedOnBookmarks` performs one `findPostByPostId` query per bookmark (N+1).

## 8. Follow / unfollow lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant UI as ProfilePage / Layout suggestion
    participant CS as ConnectionService (frontend axios)
    participant CC as ConnectionController
    participant CSvc as ConnectionServiceImpl
    participant CR as ConnectionRepository
    participant NS as NotificationService
    participant DB as MySQL

    alt follow
        UI->>CC: POST /connection/addConnection {followeeId, followerId}
        CC->>CSvc: addConnection(entity)
        CSvc->>CR: save(entity)
        CR->>DB: INSERT connections (unique follower+followee, CHECK follower<>followee)
        CSvc->>NS: createFollowNotification(followeeId, followerId, null)
        NS->>DB: INSERT notification (type FOLLOW)
        CSvc-->>UI: saved connection
    else unfollow
        UI->>CS: deleteConnectionByBothIds(followeeId, followerId)
        CS->>CC: POST /connection/deleteConnectionByFollowerAndFolloweeId
        CC->>CSvc: deleteConnectionByFollowerAndFolloweeId(followerId, followeeId)
        CSvc->>CR: findByFollowerIdAndFolloweeId
        CSvc->>CR: delete(entity)
    end
```

- `GET /connection/getUserConnections?userId=` returns `{followerList, followeeList}` where `followerList` is `findAllByFolloweeId(userId)` (rows for users following `userId`) and `followeeList` is `findAllByFollowerId(userId)` (rows for users `userId` follows). This one endpoint is correctly computed.
- `getUserFollowers(userId)` reads `findAllByFolloweeId(userId)` and maps `followerId` → users following `userId`.
- `getUserFollowees(userId)` reads `findAllByFollowerId(userId)` and maps `followeeId` → users `userId` follows.
- `generateFollowSuggestions` calls `TimelineService#getFollowees` → `ConnectionService#getUserFollowees`, then `UserService#getSuggestionsForFollowers` excludes the current user and those actual followees before returning up to 4 random candidates.
- `deleteAllConnectionsByUserId` runs one `@Transactional` bulk JPQL delete (`ConnectionRepository#deleteAllByUserId`: `followerId = :userId OR followeeId = :userId`), removing both follower and followee rows.
- `connections` table has unique `(follower_id, followee_id)`, `CHECK (follower_id <> followee_id)`, a `followee_id` index, and FKs to `users(user_id)` with `ON DELETE CASCADE ON UPDATE CASCADE` in both MySQL and Neon scripts.

## 9. Notification lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant Trigger as Triggering service (Post/Like/Connection)
    participant NS as NotificationServiceImpl
    participant NR as NotificationRepository
    participant DB as MySQL
    participant STOMP as SimpMessagingTemplate (simple broker)
    participant FE as SocketClient (browser)

    Trigger->>NS: createXNotification(notifiedUserId, triggeredByUserId, postId?)
    NS->>NS: createBaseNotification: status=UNREAD, time=now, postId
    NS->>NS: set type (MENTION/QUOTE/LIKE/REPLY/FOLLOW)
    NS->>NS: sendNotification(entity)
    NS->>NR: saveNotification(entity)
    NR->>DB: INSERT notifications
    NS->>STOMP: convertAndSendToUser(String.valueOf(notifiedUserId), "/notification", saved)
    STOMP-->>FE: STOMP MESSAGE on subscribed destination (if principal matches)
    FE->>FE: parse NotificationEntity
    FE->>FE: GET /user/getUserByUserId?userId=triggeredByUserId
    FE->>FE: toast message by notificationType
    FE->>FE: invalidateQueries(["user-notifications", userId])
```

- WebSocket handshake (`/ws`) authenticates via Spring Security's session-based HTTP handshake. A custom `DefaultHandshakeHandler` sets the STOMP principal name to `String.valueOf(userId)` derived only from the authenticated `Authentication` principal implementing `AuthenticatedUser`; HTTP endpoints still see `UserPrincipal.getUsername()` as username.
- `NotificationServiceImpl` sends with `convertAndSendToUser(String.valueOf(notifiedUserId), "/notification", ...)`; because the handshake principal name is now the same numeric `userId`, Spring's default user destination resolver maps it to the user's sessions. Persisted notifications still load through `GET /notifications/getAllNotificationsByUser`.
- No STOMP inbound message security or destination authorization is configured; `spring-security-messaging` is present but unused.
- REST surface allows any authenticated user to `POST /notifications/sendNotification` with an arbitrary `NotificationEntity`, mark any notification read (`markNotificationAsRead`), or delete any notification (`deleteNotification`); no ownership checks.
- Notification pruning: `sql-scripts/make-notification-deleting-trigger.sql` defines `AFTER INSERT` trigger on `notifications` retaining all unread plus 20 read items by deleting oldest read rows, but its `DELETE` subquery orders by `created_at`, a column that does not exist (`notifications` has `notification_time`). Consequence: the trigger creation/execution fails in MySQL (**Unverified** exactly where failure occurs; the SQL is clearly invalid against the schema). The app itself never prunes notifications.
- `NotificationEntity` fields are largely `public` (used with Lombok `@Data`), and enum columns map to `NotificationType`/`NotificationStatus`.

## 10. WebSocket communication flow

```mermaid
flowchart LR
    subgraph Frontend
        A["App.tsx useEffect\nwhen session.user exists"] --> B["connectSocket()\nWebSocket ws(s)://.../ws"]
        B --> C["Stomp.over(socket).connect({})"]
        C --> D["subscribe /user/notification"]
        D --> E["onMessage: fetch trigger user, toast,\ninvalidate notifications query"]
    end
    subgraph Backend
        W["STOMP endpoint /ws\n(stompjs, no SockJS)"] --> BR["Simple broker prefix /user\nuser destination prefix /user"]
        BR --> S["NotificationServiceImpl\nconvertAndSendToUser(userId, /notification)"]
    end
    B --- W
```

- Config (`WebSocketConfig`): broker `/user`; application destination prefix `/app` (no `@MessageMapping` handlers exist in the backend); user prefix `/user`; endpoint `/ws` with allowed origin patterns set to `twitter.frontend-url`; SockJS commented out.
- Frontend uses module-level `socketClient` and `notificationSubscription`; `App.tsx` opens a socket when a user is logged in, subscribes using the connected client, and calls `disconnectSocket()` on effect teardown. `disconnectSocket` clears handlers/state and closes raw sockets still `CONNECTING` instead of sending a STOMP disconnect; stale callbacks are ignored and subscriptions require `client.connected` and `WebSocket.OPEN` (fixes the StrictMode reload race).
- Client subscription destination is canonical `/user/notification` (resolved to the current session); server sends with user key `String.valueOf(notifiedUserId)`, which matches the handshake principal name.

## 11. Timeline generation and pagination

```mermaid
sequenceDiagram
    autonumber
    participant HP as HomePage
    participant TQ as useGetTimeline (infinite query)
    participant TC as TimelineController
    participant PS as PostServiceImpl
    participant PR as PostRepository
    participant DB as MySQL

    HP->>TQ: mount (queryKey ["timeline"])
    TQ->>TC: GET /timeline/generate?page=0&size=5
    TC->>PS: getPostsForTimeline(page=0, size=5)
    PS->>PR: findAllByOrderByCreatedAtDesc(PageRequest.of(0, 5, Sort.by("createdAt").descending()))
    PR->>DB: SELECT ... FROM posts ORDER BY created_at DESC LIMIT 5 OFFSET 0
    DB-->>PR: Page<PostEntity>
    PS->>PS: map PostMapper::mapPostEntityToPostDTO (iterates lazy mediaList)
    PS-->>TC: Page<PostDTO>
    TC-->>TQ: JSON page {content, number, last, ...}
    HP->>HP: render PostCards
    HP->>HP: IntersectionObserver sentinel enters viewport and hasNextPage
    HP->>TQ: fetchNextPage()
    TQ->>TC: GET /timeline/generate?page=1&size=5
    ...
```

- `PageRequest` is zero-based (`page=0`), `size` defaults to 10 server-side and is fixed to 5 by frontend `TimelineService.getTimeline(page)`.
- Repository method `findAllByOrderByCreatedAtDesc(Pageable)` already encodes ordering; adding `Sort.by("createdAt").descending()` in `PageRequest` is redundant but harmless.
- No filtering by followees, visibility, or privacy. All posts are in the timeline, including replies and quote retweets (they are rows in `posts`).
- `PostMapper` calls `postEntity.getMediaList()` on each `PostEntity` inside a page mapping. With `open-in-view` default true, lazy loading happens per post → N+1 query pattern (one media query per post) when media lists are accessed.
- Frontend HomePage uses `useGetTimeline` from `PostQueries.ts` as a `useInfiniteQuery`.
- Frontend `HomePage` also fetches the current user's full likes list (`useGetPostLikesByUser`) and bookmarks list (`useGetUsersBookmarks`) to determine button state for every post.
- `getNextPageParam` returns `undefined` when `lastPage.last === true`, else `lastPage.number + 1`; no explicit total count check.
- Search (`/timeline/getSearchResult?input=`): user search uses `findByUsernameContainingIgnoreCaseOrNameContainingIgnoreCase`; post search uses `findByPostTextContainingIgnoreCase`. Backend returns ID lists only; frontend fetches every user and post by ID individually.

## 12. Media upload lifecycle

```mermaid
sequenceDiagram
    autonumber
    participant UI as PostingArea / PostModal / EditProfileModal
    participant MC as MediaController
    participant MS as MediaServiceImpl
    participant CL as Cloudinary API
    participant DB as MySQL

    UI->>MC: POST /media/uploadMedia multipart (field "media")
    MC->>MC: if file empty -> RuntimeException("Media is empty.")
    MC->>MS: uploadFile(file)
    MS->>MS: contentType logged; multipartFile.getBytes()
    MS->>CL: uploader().upload(bytes, {public_id: UUID, resource_type: "auto"})
    CL-->>MS: Map result
    MS-->>MC: uploadResult.get("url")
    MC-->>UI: URL string (or null on caught exception, HTTP 200)
    UI->>PostCtl: POST /post/addPost with mediaList [{mediaUrl, userId, mediaType}]
    PostCtl->>DB: INSERT posts + post_media
```

- Deletion: `POST /media/deleteMedia` expects form/query parameter `imageUrl` (`@RequestParam String imageUrl`). `MediaServiceImpl#deleteFile` extracts public ID: substring after `/upload/`, strips leading `v\d+/` version segment if present, removes extension after last dot, then `cloudinary.uploader().destroy(publicId, emptyMap)`. No validation that the URL belongs to the current user or to the app's Cloudinary account.
- `PostServiceImpl#deletePostByPostId` invokes Cloudinary delete only when media URL contains `res.cloudinary`, then removes `post_media` rows and the post.
- Frontend `frontend/src/api/service/MediaService.ts#deleteMedia` sends `imageUrl` as the raw request body (no `params` wrapper); backend expects `@RequestParam`, so this request fails with HTTP 400 missing parameter (confirmed contract mismatch).
- Limits: `spring.servlet.multipart.max-file-size=20MB`, `max-request-size=50MB`; no MIME/extension/type validation in backend (`MediaServiceImpl` prints content type only and uses `resource_type=auto`).
- Frontend attachment limit is 4 per post (UI-level only); backend `PostController` does not enforce attachment count or type.
- `EditProfileModal` uses `MediaService` for profile/background upload and delete; `GiphyDialogBox` adds Giphy URL directly as a `GIF` media item without uploading to Cloudinary.

## 13. Database entity relationships

```mermaid
erDiagram
    USERS ||--o{ USERS_ROLES : has
    ROLES ||--o{ USERS_ROLES : assigned_to
    USERS ||--o{ POSTS : creates
    USERS ||--o{ POST_MEDIA : owns
    POSTS ||--o{ POST_MEDIA : contains
    POSTS ||--o{ LIKES : receives
    POSTS ||--o{ BOOKMARKS : receives
    USERS ||--o{ LIKES : gives
    USERS ||--o{ BOOKMARKS : gives
    USERS ||--o{ CONNECTIONS : follower
    USERS ||--o{ CONNECTIONS : followee
    USERS ||--o{ NOTIFICATIONS : notified
    USERS ||--o{ NOTIFICATIONS : triggers
    POSTS ||--o{ POSTS : quoted_post
    POSTS ||--o{ POSTS : reply_to
    POSTS ||--o{ NOTIFICATIONS : references_optional

    USERS {
        BIGINT user_id PK
        VARCHAR username UK
        VARCHAR name
        VARCHAR email
        VARCHAR bio
        VARCHAR website
        VARCHAR location
        VARCHAR password "BCrypt hash"
        BOOLEAN enabled
        VARCHAR profile_photo
        VARCHAR background_photo
        TIMESTAMP joined_date "DB default"
    }
    ROLES {
        INT role_id PK
        VARCHAR role_name
    }
    USERS_ROLES {
        BIGINT user_id PK,FK
        INT role_id PK,FK
    }
    POSTS {
        BIGINT post_id PK
        BIGINT user_id "no FK in script"
        VARCHAR post_text
        BIGINT quoted_post_id FK "SET NULL"
        BIGINT reply_to_post_id FK "SET NULL"
        ENUM post_type "ORIGINAL,REPLY,QUOTE (DB); entity also has RETWEET"
        ENUM visibility "PUBLIC,PRIVATE,FOLLOWERS"
        TIMESTAMP created_at
        TIMESTAMP updated_at
    }
    POST_MEDIA {
        BIGINT media_id PK
        BIGINT post_id FK "CASCADE"
        BIGINT user_id "no FK"
        VARCHAR media_url
        ENUM media_type "IMAGE,VIDEO,GIF"
    }
    LIKES {
        BIGINT like_id PK
        BIGINT liked_by_user_id "UK(liked_by,liked_post), no FK"
        BIGINT liked_post_id FK "CASCADE"
        TIMESTAMP liked_at
    }
    BOOKMARKS {
        BIGINT bookmark_id PK
        BIGINT bookmarked_by_user_id "UK(bookmarked_by,bookmarked_post), no FK"
        BIGINT bookmarked_post_id "no FK in script"
        TIMESTAMP bookmarked_at
    }
    CONNECTIONS {
        BIGINT connection_id PK
        BIGINT follower_id FK "UK(follower,followee), CHECK <>, CASCADE"
        BIGINT followee_id FK "CASCADE, indexed"
    }
    NOTIFICATIONS {
        BIGINT notification_id PK
        BIGINT post_id "nullable, no FK"
        ENUM notification_type "MENTION,QUOTE,LIKE,REPLY,FOLLOW"
        ENUM notification_status "UNREAD,READ"
        TIMESTAMP notification_time
        BIGINT notified_user_id
        BIGINT triggered_by_user_id
    }
```

Notes on mapping versus DDL:

- JPA mappings are entity-level; SQL scripts do not define all JPA-implied constraints. E.g., `bookmarks` has no FK at all in DDL although `BookmarkEntity` has `@ManyToOne`; `likes.liked_by_user_id`, `post_media.user_id`, `posts.user_id`, and notification user IDs have no FKs (connections FKs were added with C-06).
- `users_roles` is the join table for user's role; only `ROLE_USER` is assigned in code, and `UserPrincipal` hardcodes `ROLE_USER` authority.
- `blocked_users` table appears in `sql-scripts/create-follower-followee-table.sql` but has no JPA entity or usage (unverified schema exact columns; see script).
- `notifications.post_id` has no FK and can be null (e.g., FOLLOW notifications).
- `PostEntity.mediaList`, `likes`, `bookmarks` are `@OneToMany(cascade = ALL, orphanRemoval = true)`; ORM-level cascade is used for likes/bookmarks cleanup when deleting a post via JPA, plus explicit media row deletion.
- `posts.post_type` DB enum lacks `RETWEET` while entity enum includes it; MySQL would reject retweet inserts if used, but no retweet code path exists.

## 14. Transaction management

- Spring Data JPA repository methods are transactional by default (`SimpleJpaRepository`), so individual `save`/`delete`/`find` calls run in their own transactions.
- Explicit annotations:
  - `UserServiceImpl#deleteUserAccount` uses Spring `@Transactional` and covers orchestration cleanup (likes, bookmarks, connections), `users_roles` link deletion, and user deletion in one transaction; cleanup failures propagate and roll back. `UserController#deleteAccount` invalidates the session only after this call returns successfully.
  - `OrchestrationServiceImpl#deleteUserAccountAndLikesAndConnections`, `LikeServiceImpl#deleteAllLikesByUserId`, `BookmarkServiceImpl#deleteAllBookmarksByUserId`, and `ConnectionServiceImpl#deleteAllConnectionsByUserId` are `@Transactional` and join the account-deletion transaction via default propagation.
  - `NotificationController#getUnreadNotificationsCount` uses `org.springframework.transaction.annotation.Transactional(readOnly = true)`.
- Other multi-step operations remain non-transactional:
  - `AuthController#register` (uniqueness check then insert) — race condition possible.
  - `PostServiceImpl#addPost` (save post, then notifications) and `deletePostByPostId` (delete media rows, delete post, external Cloudinary calls).
  - `ConnectionServiceImpl#addConnection` (save + notification).
  - `LikeServiceImpl#saveLikeEntity`, `BookmarkServiceImpl#removeBookmark`.
- Notifications referencing a deleted user are left untouched (`notified_user_id` / `triggered_by_user_id` have no FK); consumers may see rows pointing to a missing user ID.
- JPA `open-in-view` default is enabled (Spring Boot default true, not overridden), so lazy loads during DTO mapping/JSON serialization still work on the request thread (leading to N+1 queries).
- No `@Transactional(propagation/rollbackFor)` customization, no optimistic locking (`@Version`), and no outbox/event publication.

## 15. External service integrations

| Integration | Code path | Configuration |
|---|---|---|
| MySQL | Spring Data JPA datasource across all repositories | `spring.datasource.url/username/password`; Hibernate dialect auto-detected from MySQL driver; time zone UTC |
| Cloudinary | `media.internal.config.CloudinaryConfig`, `MediaServiceImpl` | `cloudinary.cloud_name`, `cloudinary.api_key`, `cloudinary.api_secret` resolved from `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` env placeholders |
| WebSocket/STOMP | `notification.internal.websocket.WebSocketConfig`, `NotificationServiceImpl`, frontend `socket/SocketClient.tsx` | endpoint `/ws`; allowed origin `twitter.frontend-url` (`REACT_WEBSITE_URL`) |
| Giphy | Frontend `GiphyDialogBox`, `constants/GiphyApi.ts` (direct browser calls) | `VITE_GIPHY_API` |
| Springdoc OpenAPI | Dependency on classpath only; no custom config or annotations | default `/v3/api-docs`, `/swagger-ui/*` paths (would be blocked by Security unless permitted — no permit rules exist; **Unverified** UI access) |
| Actuator | `spring-boot-starter-actuator` and Modulith actuator/observability on classpath; no endpoint exposure config | default Boot exposure (`/actuator/health`); requests still require authentication because Security has no permit rule for `/actuator/**` (**Unverified** behavior) |

## 16. Verified build state after cleanup

Unused import lines were removed from Java sources (`UserServiceImpl`, `ConnectionService`, `ConnectionServiceImpl`, `BookmarkServiceImpl`, `TimelineController`, `TimelineService`). Backend compiles successfully with:

```bash
cd backend
./mvnw -o -DskipTests compile   # BUILD SUCCESS
```

No tests were executed as part of this documentation task; runtime claims marked **Unverified** depend on MySQL schema state and browser/WebSocket behavior.
