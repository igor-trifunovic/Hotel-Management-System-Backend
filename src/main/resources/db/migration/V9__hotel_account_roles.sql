-- The role belongs to the account. Membership defines its hotel scope.
ALTER TABLE users ADD COLUMN disabled boolean NOT NULL DEFAULT false;

UPDATE users SET role = 'MANAGER' WHERE role = 'ADMIN';
UPDATE users u SET role = 'RECEPTIONIST'
WHERE u.role = 'USER' AND EXISTS (SELECT 1 FROM hotel_staff s WHERE s.user_id = u.id);

ALTER TABLE users ADD CONSTRAINT ck_users_role
    CHECK (role IN ('USER', 'RECEPTIONIST', 'MANAGER'));

-- Guests created at the front desk can be associated before their first booking.
CREATE TABLE hotel_guest (
    user_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    hotel_id bigint NOT NULL REFERENCES hotel(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, hotel_id)
);
CREATE INDEX idx_hotel_guest_hotel ON hotel_guest(hotel_id);

CREATE VIEW hotel_account_scope AS
    SELECT user_id, hotel_id FROM hotel_staff
    UNION
    SELECT user_id, hotel_id FROM hotel_guest
    UNION
    SELECT r.user_id, room.hotel_id FROM reservation r JOIN room ON room.id = r.room_id;
