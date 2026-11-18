-- Northstar Digital Labs. Run in the Company Neon database after company schema setup.
BEGIN;
INSERT INTO company.industries(industry_name,description)
VALUES('Information Technology','Software, IT services and digital products')
ON CONFLICT(industry_name) DO NOTHING;
INSERT INTO company.locations(city_name,region)
SELECT 'Ha Noi','Northern Vietnam'
WHERE NOT EXISTS(SELECT 1 FROM company.locations WHERE city_name='Ha Noi' AND region='Northern Vietnam');

INSERT INTO company.companies(id,company_name,user_id,verification_status,logo_url,cover_image_url,
 description,tax_code,website,company_size,founded_year,contact_email,contact_phone,address,
 location_id,industry_id,created_at,updated_at,version)
SELECT 'b1000000-0000-4000-8000-000000000001'::uuid,'Northstar Digital Labs',
 'a1000000-0000-4000-8000-000000000001'::uuid,'VERIFIED',
 'https://placehold.co/256x256?text=Northstar','https://placehold.co/1600x400?text=Northstar',
 'Northstar Digital Labs phát triển nền tảng thương mại số và sản phẩm SaaS cho doanh nghiệp tại Việt Nam.',
 '0109999001','https://northstar-demo.example.test',85,2018,'careers@northstar-demo.vn','+84-24-7300-8800',
 'Tầng 12, Cầu Giấy, Hà Nội',l.id,i.industry_id,now(),now(),0
FROM company.locations l CROSS JOIN company.industries i
WHERE l.city_name='Ha Noi' AND l.region='Northern Vietnam' AND i.industry_name='Information Technology'
ON CONFLICT(id) DO UPDATE SET company_name=excluded.company_name,user_id=excluded.user_id,
 verification_status=excluded.verification_status,logo_url=excluded.logo_url,cover_image_url=excluded.cover_image_url,
 description=excluded.description,tax_code=excluded.tax_code,website=excluded.website,company_size=excluded.company_size,
 founded_year=excluded.founded_year,contact_email=excluded.contact_email,contact_phone=excluded.contact_phone,
 address=excluded.address,location_id=excluded.location_id,industry_id=excluded.industry_id,updated_at=now();
COMMIT;
