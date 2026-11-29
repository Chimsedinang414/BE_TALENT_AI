-- Preserve relationship keys in CDC before-images, including updates and physical deletes.
ALTER TABLE company.companies REPLICA IDENTITY FULL;
ALTER TABLE company.industries REPLICA IDENTITY FULL;
ALTER TABLE company.locations REPLICA IDENTITY FULL;
