-- Reject ambiguous existing names instead of silently merging referenced locations.
-- Also protects concurrent create/update requests after the application duplicate check.
CREATE UNIQUE INDEX uk_locations_normalized_name
    ON company.locations (lower(btrim(city_name)));
