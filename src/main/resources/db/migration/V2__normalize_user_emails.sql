-- The app now trims and lowercases emails, so stored ones must match or those users cannot log in.
-- If two accounts differ only by case or spacing, the unique constraint fails the whole
-- migration and nothing changes: decide by hand which account keeps the address.
UPDATE users
SET email = lower(btrim(email, E' \t\r\n'))
WHERE email <> lower(btrim(email, E' \t\r\n'));
