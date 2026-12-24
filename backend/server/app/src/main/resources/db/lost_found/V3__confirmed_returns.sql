CREATE UNIQUE INDEX one_completed_claim_per_post ON lost_found.claims(post_id)
    WHERE status = 'COMPLETED';

CREATE VIEW lost_found.confirmed_returns AS
SELECT p.id AS post_id,
       CASE WHEN p.type = 'FOUND' THEN p.author_id ELSE c.applicant_id END AS giver_id,
       CASE WHEN p.type = 'FOUND' THEN c.applicant_id ELSE p.author_id END AS receiver_id
FROM lost_found.posts p
JOIN lost_found.claims c ON c.post_id = p.id
WHERE p.status = 'RETURNED' AND c.status = 'COMPLETED';

CREATE VIEW lost_found.ratings AS
SELECT giver_id AS user_id, count(*) AS points
FROM lost_found.confirmed_returns
GROUP BY giver_id;
