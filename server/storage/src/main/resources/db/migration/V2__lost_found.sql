CREATE SCHEMA lost_found;

CREATE TABLE lost_found.posts (
    id UUID PRIMARY KEY,
    author_id UUID NOT NULL REFERENCES identity.users(id),
    type VARCHAR(5) NOT NULL CHECK (type IN ('LOST', 'FOUND')),
    title VARCHAR(120) NOT NULL CHECK (char_length(trim(title)) BETWEEN 3 AND 120),
    description VARCHAR(3000) NOT NULL CHECK (char_length(trim(description)) BETWEEN 10 AND 3000),
    category VARCHAR(20) NOT NULL CHECK (category IN ('ELECTRONICS', 'DOCUMENTS', 'KEYS', 'CLOTHING', 'BAGS', 'OTHER')),
    campus VARCHAR(80) NOT NULL CHECK (char_length(trim(campus)) > 0),
    location VARCHAR(160) NOT NULL CHECK (char_length(trim(location)) > 0),
    event_date DATE NOT NULL CHECK (event_date >= DATE '2000-01-01'),
    status VARCHAR(8) NOT NULL CHECK (status IN ('ACTIVE', 'RETURNED', 'CLOSED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL CHECK (updated_at >= created_at)
);
CREATE INDEX posts_search_idx ON lost_found.posts(status, created_at DESC, id DESC);
CREATE INDEX posts_author_idx ON lost_found.posts(author_id, status, created_at DESC);
CREATE INDEX posts_category_date_idx ON lost_found.posts(category, event_date);

CREATE TABLE lost_found.claims (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES lost_found.posts(id),
    applicant_id UUID NOT NULL REFERENCES identity.users(id),
    evidence VARCHAR(2000) NOT NULL CHECK (char_length(trim(evidence)) BETWEEN 10 AND 2000),
    contact VARCHAR(200) NOT NULL CHECK (char_length(trim(contact)) BETWEEN 3 AND 200),
    status VARCHAR(10) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'WITHDRAWN', 'COMPLETED', 'CLOSED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL CHECK (updated_at >= created_at)
);
CREATE UNIQUE INDEX one_open_claim_per_applicant ON lost_found.claims(post_id, applicant_id)
    WHERE status IN ('PENDING', 'ACCEPTED');
CREATE UNIQUE INDEX one_accepted_claim_per_post ON lost_found.claims(post_id) WHERE status = 'ACCEPTED';
CREATE INDEX claims_post_idx ON lost_found.claims(post_id, created_at DESC, id DESC);
CREATE INDEX claims_applicant_idx ON lost_found.claims(applicant_id, created_at DESC, id DESC);
