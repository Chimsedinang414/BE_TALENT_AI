INSERT INTO jobs.job_categories(category_name, description) VALUES
    ('Software Engineering', 'Software development and engineering'),
    ('Data and AI', 'Data engineering, analytics and artificial intelligence'),
    ('Product and Design', 'Product management and design')
ON CONFLICT (category_name) DO NOTHING;
INSERT INTO jobs.skills(skill_name) VALUES
    ('Java'), ('Spring Boot'), ('PostgreSQL'), ('Docker'), ('Kafka'), ('Python'), ('JavaScript'), ('React')
ON CONFLICT (skill_name) DO NOTHING;
