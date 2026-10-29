-- Optional development reference data. Run as postgres in searchjob_company.
-- Repeatable; does not replace existing rows.
BEGIN;
INSERT INTO company.industries (industry_name, description)
VALUES
    ('Information Technology', 'Software, IT services and digital products'),
    ('Finance and Banking', 'Financial services, banking and insurance'),
    ('Education', 'Education and training'),
    ('Manufacturing', 'Industrial production and manufacturing'),
    ('Retail and E-commerce', 'Retail, wholesale and online commerce')
ON CONFLICT (industry_name) DO NOTHING;

INSERT INTO company.locations (city_name, region)
SELECT seed.city_name, seed.region
FROM (VALUES
    ('Ha Noi', 'Northern Vietnam'),
    ('Da Nang', 'Central Vietnam'),
    ('Ho Chi Minh City', 'Southern Vietnam')
) AS seed(city_name, region)
WHERE NOT EXISTS (
    SELECT 1 FROM company.locations existing
    WHERE existing.city_name = seed.city_name AND existing.region = seed.region
);
COMMIT;
