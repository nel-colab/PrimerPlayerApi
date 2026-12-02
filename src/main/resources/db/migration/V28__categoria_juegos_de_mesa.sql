-- Categoría general "Juegos de mesa" (hoja: los productos se asignan directo a ella). Se subdivide por tipo
-- (Estrategia, Familiar, Party, Cooperativo, Expansión...) y la editorial va en marca, igual que el resto de
-- categorías generales de V13. Si ya existe (creada desde la configuración con ese slug), no se duplica.
INSERT INTO categoria (slug, titulo, parent_id, es_hoja, orden)
VALUES ('juegos-de-mesa', 'Juegos de mesa', NULL, TRUE, 60)
ON CONFLICT (slug) DO NOTHING;
