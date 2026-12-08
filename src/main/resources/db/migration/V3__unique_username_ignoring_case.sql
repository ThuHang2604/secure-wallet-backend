-- "Alice" and "alice" must not both exist. The stored username keeps the case it was typed in.
-- If such pairs already exist, creating the index fails and nothing changes. Find them with:
--   SELECT lower(username) FROM users GROUP BY lower(username) HAVING count(*) > 1;
-- then rename by hand and start the app again.
CREATE UNIQUE INDEX users_username_lower_key ON users (lower(username));
