# Hotel Management System — Backend

HMS is a Spring Boot REST API for small and medium-sized hotels. Guests book directly and reception staff manage the same rooms and reservations in PostgreSQL. Once a booking is committed, the next availability check at reception reflects it.

[React frontend and staff workspace](https://github.com/igor-trifunovic/Hotel-Management-System-Frontend) · [REST endpoints](#rest-endpoints) · [Local setup](#local-setup) · [Tests](#tests)

## What works today

**Stack:** Java 21, Spring Boot 3.5.9, Spring Security, JJWT, BCrypt, Spring Data JPA, PostgreSQL, Flyway and Maven.

| User | Workflow |
| --- | --- |
| Visitor | Browse hotels and galleries, get name and location suggestions, compare available room counts and minimum nightly prices for a stay. |
| Guest | Register, sign in, reset a password by email, book a physical room, view personal reservations, change dates and cancel. |
| Hotel staff | List and create rooms, replace a room's bed configuration, view non-cancelled reservations, book for an existing guest and cancel a booking. |
| Platform administrator | Create hotels and rooms, list users and inspect reservations by hotel. Staff operations also require hotel membership. |

### How booking works

A stay includes the arrival night and excludes the departure date. A guest leaving on July 14 frees the room for another arrival on July 14. Cancelled reservations stay in the database and no longer block availability.

Availability is a point-in-time result. When a booking arrives, the service locks the physical room in a transaction, checks for overlaps again and returns **409 Conflict** if another booking took the dates. A date change excludes the reservation being edited from the overlap check.

The server calculates the total from the nightly room price and number of nights. It stores that total on the reservation. Changing the room price leaves existing totals intact. Editing stay dates currently reprices the **entire stay** at the current nightly rate.

## Room categories and beds (HMS-13)

Flyway V7 introduced hotel-specific room categories. V8 links physical rooms to categories, adds occupancy limits and stores bed types and quantities. A category such as `Standard` belongs to one hotel. A bed type describes a bed's capacity and price supplement. The `room_bed` table stores one row per room and bed type.

The public API still uses `SINGLE_BED` and `DOUBLE_BED` for the legacy `roomType` field. Creating a room through that API sets up its Standard category, initial bed and price adjustment. Occupancy-aware guest search and a public category catalog are future work.

### Replace the beds in a room

Send the complete desired configuration. In this example, room ID `15` belongs to hotel `7` and bed type `8` is a single bed belonging to that hotel. Substitute existing IDs from your database.

```http
PUT /api/staff/rooms/15/beds?hotelId=7
Authorization: Bearer <staff-token>
Content-Type: application/json

[{"bedTypeId": 8, "quantity": 2}]
```

On success the API returns **204 No Content**. Repeating the request leaves two single beds in the room. Any omitted bed types are removed.

- Each bed type can appear once in the request. The sum of quantities must be between one and three.
- The combined bed capacity must cover the room's configured maximum occupancy.
- The service recalculates the nightly price as `category base price + room adjustment + sum(quantity × bed supplement)`. The result must be positive and fit `DECIMAL(10,2)`.
- Staff membership and hotel-scoped lookups run before the service writes changes. Composite foreign keys enforce hotel boundaries in PostgreSQL.

For local development, look up the IDs for a hotel you manage:

```sql
SELECT id, room_number, max_occupancy, price FROM room WHERE hotel_id = 7;
SELECT id, name, capacity, price FROM bed_type WHERE hotel_id = 7;
```

## Local setup

Use **JDK 21** and a running PostgreSQL instance. The project includes the Maven wrapper. Docker is needed for the standard integration test suite.

1. Create a database owned by the application role. Run this as a PostgreSQL administrator, replacing `hms_app` with your existing role.

   ```sql
   CREATE DATABASE hotelmanagementsystem OWNER hms_app;
   ```

2. In the repository root, create a local `.env` file or supply the same values through the environment. Replace the placeholders and keep credentials out of Git.

   ```properties
   DB_USERNAME=hms_app
   DB_PASSWORD=<database-password>
   JWT_SECRET=<base64-encoded-256-bit-key>
   MAIL_USERNAME=<smtp-account>
   MAIL_PASSWORD=<smtp-app-password>
   ```

   The default JDBC URL is `jdbc:postgresql://localhost:5432/hotelmanagementsystem`. For a second local instance, set `spring.datasource.url=jdbc:postgresql://127.0.0.1:5433/hotelmanagementsystem` in `.env`. To run the API on a different port, set `server.port=8081` and point the frontend's `VITE_API_URL` at that port.

   To generate a fresh local JWT secret in PowerShell, run the following in the same terminal you will use for Maven. The value stays in that process environment.

   ```powershell
   $key = New-Object byte[] 32
   [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key)
   $env:JWT_SECRET = [Convert]::ToBase64String($key)
   ```

3. Start the API from the project root. Flyway applies pending migrations at startup.

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

   On macOS or Linux, use `./mvnw spring-boot:run`. The default API origin is `http://localhost:8080`. The default browser origin and password-reset links use `http://localhost:3000`. If the frontend uses a different port, update both `app.cors.allowed.origins` and `app.frontend.url`. The mail configuration uses Gmail SMTP with STARTTLS.

4. Verify the public catalog with `GET /api/hotels?page=0&size=1`. A fresh database can return an empty `content` array. Create a hotel before adding its first room.

### Local accounts and staff access

Registration creates a `USER`. For local setup, promote an existing account if needed and assign staff using actual user and hotel IDs. These are separate permissions.

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'admin@example.com';
INSERT INTO hotel_staff (user_id, hotel_id) VALUES (42, 7);
```

Sign in with `POST /api/auth/login` and send `Authorization: Bearer <token>` on protected requests. Every staff operation checks current membership for the requested hotel. Missing authentication on staff routes returns `401`. Missing membership returns `403`. A room, bed type or reservation outside that hotel returns `404` when looked up within the authorized hotel.

## REST endpoints

Paths are relative to the API origin. Dates use ISO `YYYY-MM-DD`. Use `checkIn` and `checkOut` in search parameters, and `checkInDate` and `checkOutDate` in booking bodies.

| Access | Method | Path |
| --- | --- | --- |
| Public | POST | `/api/auth/register`, `/api/auth/login`, `/api/auth/forgot-password`, `/api/auth/reset-password` |
| Public | GET | `/api/hotels`, `/api/hotels/{id}`, `/api/hotels/suggestions?query=Berlin` |
| Public | GET | `/api/search?query=Berlin&checkIn=2030-07-10&checkOut=2030-07-13` |
| Public | GET | `/api/availability?hotelId=7&checkIn=2030-07-10&checkOut=2030-07-13`, `/api/rooms?hotelId=7` |
| Signed in | POST | `/api/reservations` |
| Signed in | GET | `/api/reservations/me` |
| Reservation owner | PUT, DELETE | `/api/reservations/{id}` |
| ADMIN | POST | `/api/hotels`, `/api/rooms` |
| ADMIN | GET | `/api/users`, `/api/admin/test`, `/api/reservations?hotelId=7` |
| Hotel staff | GET | `/api/staff/rooms?hotelId=7` |
| Hotel staff | POST | `/api/staff/rooms` |
| Hotel staff | PUT | `/api/staff/rooms/{roomId}/beds?hotelId=7` |
| Hotel staff | GET, POST | `/api/staff/hotels/{hotelId}/reservations` |
| Hotel staff | DELETE | `/api/staff/hotels/{hotelId}/reservations/{reservationId}` |

**Create a room.** Send `{"hotelId":7,"roomNumber":"101","roomType":"DOUBLE_BED","price":120.00}`. Duplicate room numbers within a hotel return `409`.

**Book for a guest.** Send `{"guestId":42,"roomId":15,"checkInDate":"2030-07-10","checkOutDate":"2030-07-13"}` to the staff booking route. Guest self-booking uses the same fields except `guestId`, which comes from the authenticated account. For three nights at €120, the total is €360.

**Review reception bookings.** Use `?page=0&size=20` for the first page. The list excludes cancelled reservations and sorts by check-in date and ID, both descending. Staff cancellation returns `204`.

## Code and database

The backend runs as a single Spring Boot application. Controllers handle HTTP and map DTOs, services enforce business rules and transaction boundaries, and Spring Data repositories query PostgreSQL.

| Source | What to look for |
| --- | --- |
| [ReservationService](src/main/java/com/example/hotelmanagementsystem/service/ReservationService.java) | Guest and staff bookings, date changes, overlap checks and cancellations |
| [RoomConfigurationService](src/main/java/com/example/hotelmanagementsystem/service/RoomConfigurationService.java) | Room locking, bed replacement, capacity validation and price recalculation |
| [HotelStaffAccess](src/main/java/com/example/hotelmanagementsystem/service/HotelStaffAccess.java) | Hotel membership checks |
| [Flyway migrations](src/main/resources/db/migration) | V1–V6 core booking schema, authentication support, images and staff membership. V7–V8 categories, occupancy, bed types and assignments. |

Flyway owns the schema. Hibernate DDL generation is disabled. Start new installations on an empty PostgreSQL database. Existing installations with the V7 schema should apply V8 through Flyway. V8 preserves existing nightly prices using a hotel-specific Standard category, room adjustments and an initial bed configuration. Back up existing data before upgrading.

## Tests

With Docker running, execute `.\mvnw.cmd verify` on Windows or `./mvnw verify` on macOS/Linux. Integration tests use PostgreSQL 14 through Testcontainers and apply the Flyway migrations. The suite covers concurrent reservations, guest and reception workflows, staff access, room inventory and bed configuration.

To run the HTTP-level inventory and bed access test alone:

```powershell
.\mvnw.cmd "-Dtest=StaffRoomInventoryTest" test
```

## Roadmap

The next guest-facing work is to expose room categories, bed layouts and occupancy limits in availability search. Later milestones include rate plans and nightly price history, arrivals and departures, housekeeping, guest folios, payments and reporting. The longer-term goal is a modular monolith that can serve multiple independent hotel operators.
