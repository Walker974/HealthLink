-- Reference services offered by the public search and equipment registration.
-- Preserve existing names and inactive entries when upgrading an existing database.
-- Legacy imports may have assigned IDs without advancing the Hibernate sequence.
SELECT setval('imaging_types_seq', GREATEST(
    (SELECT last_value FROM imaging_types_seq),
    COALESCE((SELECT MAX(id) FROM imaging_types), 1)
));

INSERT INTO imaging_types
    (id, code, name, version, active, created_date, last_modified_date)
SELECT nextval('imaging_types_seq'), catalog.code, catalog.name,
       0, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM (VALUES
    ('MRI', 'Magnetic resonance imaging'),
    ('CT', 'Computed tomography'),
    ('XRAY', 'X-ray imaging'),
    ('US', 'Ultrasound imaging')
) AS catalog(code, name)
WHERE NOT EXISTS (
    SELECT 1 FROM imaging_types existing WHERE existing.code = catalog.code
)
ON CONFLICT (code) DO NOTHING;
