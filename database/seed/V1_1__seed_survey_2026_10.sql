-- =====================================================================
-- Dữ liệu khảo sát tháng 10/2026, đọc thủ công từ Google Maps và fanpage công khai.
-- CHỈ DÙNG ĐỂ PHÁT TRIỂN VÀ KIỂM THỬ, không xuất bản khi chưa được quán xác nhận.
-- Chỉ nạp ở môi trường dev (Flyway location filesystem:../database/seed).
-- Sinh từ bản cũ seed_survey_2026_10.sql bằng script chuyển đổi; sửa trực tiếp tệp này từ nay.
--
-- Quy ước chuyển đổi:
--   brand -> chains; venue.district -> venues.ward; facebook_url -> venue_pages
--   category 'uncertain' -> status HIDDEN (chưa chắc là music box)
--   opening_hours jsonb -> bảng opening_hours; '24:00' -> 00:00; 00:00-00:00 = mở 24 giờ
--   price_rule -> sources + price_lists (origin ADMIN) + price_rules; end_time NULL -> giờ đóng cửa
--   venue_event -> sources + events; bài không ghi ngày: start = ngày thu thập, end = +30 ngày (end_guessed)
--   merge_candidate đã quyết định -> venues.status MERGED + audit_log
-- =====================================================================

-- Chuỗi
INSERT INTO chains (name, normalized_name, slug) VALUES
  ('Lici Music Box', 'lici music box', 'lici'),
  ('Playik', 'playik', 'playik'),
  ('ZSpace', 'zspace', 'zspace'),
  ('Man Mát Station', 'man mat station', 'man-mat-station'),
  ('H-Zone', 'h-zone', 'h-zone'),
  ('Bingbox', 'bingbox', 'bingbox'),
  ('AKang', 'akang', 'akang'),
  ('Muzic Box', 'muzic box', 'muzic-box'),
  ('MOODI', 'moodi', 'moodi');

-- Quán (68)
INSERT INTO venues (chain_id, name, slug, address_raw, ward, location, phone, status) VALUES
  ((SELECT id FROM chains WHERE slug = 'h-zone'), 'H-Zone Music Box Hồ Tùng Mậu', 'h-zone-music-box-ho-tung-mau', '324 Đ. Hồ Tùng Mậu, Phú Diễn, Hà Nội, Việt Nam', 'Phú Diễn',
   ST_SetSRID(ST_MakePoint(105.7645269, 21.040861), 4326)::geography, '+84 352 666 368', 'ACTIVE'),
  (NULL, 'Si Mê Music Box', 'si-me-music-box', '32 Ng. 92 Đ. Nguyễn Khánh Toàn, Nghĩa Đô, Hà Nội 10000, Việt Nam', 'Nghĩa Đô',
   ST_SetSRID(ST_MakePoint(105.8028701, 21.0381642), 4326)::geography, '+84 936 009 015', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'playik'), 'Playik Music Box Dịch Vọng Hậu', 'playik-music-box-dich-vong-hau', '2 Ng. 82 P. Dịch Vọng Hậu, Cầu Giấy, Hà Nội 10000, Việt Nam', 'Cầu Giấy',
   ST_SetSRID(ST_MakePoint(105.7853411, 21.0297195), 4326)::geography, '+84 865 282 747', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'man-mat-station'), 'Man Mát Music Box Cầu Giấy', 'man-mat-music-box-cau-giay', '86 P. Hạ Yên Quyết, Cầu Giấy, Hà Nội, Việt Nam', 'Cầu Giấy',
   ST_SetSRID(ST_MakePoint(105.7956164, 21.0209146), 4326)::geography, '+84 396 325 242', 'ACTIVE'),
  (NULL, 'IKA Music Box', 'ika-music-box', '157 P. Hoa Bằng, Yên Hòa, Hà Nội, Việt Nam', 'Yên Hòa',
   ST_SetSRID(ST_MakePoint(105.7953833, 21.0249185), 4326)::geography, '+84 375 228 278', 'HIDDEN'),
  (NULL, 'SOL MUSIC BOX', 'sol-music-box', '233 P. Quan Hoa, Nghĩa Đô, Hà Nội, Việt Nam', 'Nghĩa Đô',
   ST_SetSRID(ST_MakePoint(105.8060057, 21.0374565), 4326)::geography, '+84 925 939 266', 'ACTIVE'),
  (NULL, 'Squid Music Box', 'squid-music-box', '7 Ng. 107 P. Trần Quốc Vượng, làng Vòng, Cầu Giấy, Hà Nội, Việt Nam', 'Cầu Giấy',
   NULL, '+84 815 441 111', 'ACTIVE'),
  (NULL, 'Số 3 ngõ 143 quan Hoa Cầu giấy Hà Nội', 'so-3-ngo-143-quan-hoa-cau-giay-ha-noi', '3 143 Phố Quan Hoa, Nghĩa Đô, Hà Nội, Việt Nam', 'Nghĩa Đô',
   ST_SetSRID(ST_MakePoint(105.8041819, 21.034839), 4326)::geography, NULL, 'HIDDEN'),
  ((SELECT id FROM chains WHERE slug = 'h-zone'), 'H - Zone Music Box Phùng Khoang', 'h-zone-music-box-phung-khoang', 'lô 9 Ng.67 Đ. Phùng Khoang, Đại Mỗ, Hà Nội 10000, Việt Nam', 'Đại Mỗ',
   ST_SetSRID(ST_MakePoint(105.7904166, 20.9867732), 4326)::geography, '+84 325 666 368', 'ACTIVE'),
  (NULL, 'SS MUSIC BOX', 'ss-music-box', '26 Ng. 38 Đ. Xuân La, Xuân Đỉnh, Hà Nội 100000, Việt Nam', 'Xuân Đỉnh',
   ST_SetSRID(ST_MakePoint(105.8046583, 21.0683926), 4326)::geography, '+84 925 859 985', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'bingbox'), 'Bingbox Musicbox', 'bingbox-musicbox', 'A5 Xuân Phương Garden, Trịnh Văn Bô, Xuân Phương, Hà Nội, Việt Nam', 'Xuân Phương',
   ST_SetSRID(ST_MakePoint(105.7380337, 21.0404531), 4326)::geography, '+84 825 225 235', 'ACTIVE'),
  (NULL, 'RE Music Box', 're-music-box', '21 Đ. Phương Canh, Thị Cấm, Xuân Phương, Hà Nội 000084, Việt Nam', 'Xuân Phương',
   ST_SetSRID(ST_MakePoint(105.7507812, 21.0349515), 4326)::geography, '+84 866 434 533', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'lici'), 'Lici Music Box', 'lici-music-box', '153 Trần Đại Nghĩa, Bạch Mai, Hà Nội 100000, Việt Nam', 'Bạch Mai',
   ST_SetSRID(ST_MakePoint(105.845474, 21.0013907), 4326)::geography, '+84 946 588 890', 'ACTIVE'),
  (NULL, 'Silk Sonic music box & nintendo game', 'silk-sonic-music-box-nintendo-game', '79 P. Huế, Chợ Hôm, Hai Bà Trưng, Hà Nội 110000, Việt Nam', 'Hai Bà Trưng',
   ST_SetSRID(ST_MakePoint(105.8516772, 21.0174507), 4326)::geography, '+84 337 753 599', 'HIDDEN'),
  (NULL, 'Chúp Chill MUSIC BOX Trần Đại Nghĩa', 'chup-chill-music-box-tran-dai-nghia', '10 Ng. 84 P. Trần Đại Nghĩa, Bạch Mai, Hà Nội, Việt Nam', 'Bạch Mai',
   ST_SetSRID(ST_MakePoint(105.8454693, 20.9986507), 4326)::geography, '+84 969 754 186', 'HIDDEN'),
  (NULL, 'Đậm So Musicbox', 'dam-so-musicbox', '8 Hồ Linh Quang, Văn Miếu - Quốc Tử Giám, Hà Nội, Việt Nam', 'Văn Miếu - Quốc Tử Giám',
   NULL, '+84 395 209 271', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'zspace'), 'ZSpace Lê Thanh Nghị - Korean Music Box', 'zspace-le-thanh-nghi-korean-music-box', '2R2V+M64, Bạch Mai, Hà Nội, Việt Nam', 'Bạch Mai',
   ST_SetSRID(ST_MakePoint(105.8430781, 21.0016375), 4326)::geography, '+84 1900 3281', 'ACTIVE'),
  (NULL, 'Ising Musicbox', 'ising-musicbox', 'Tầng 1, 461 Trương Định, Tương Mai, Hà Nội, Việt Nam', 'Tương Mai',
   ST_SetSRID(ST_MakePoint(105.8466645, 20.9849716), 4326)::geography, '+84 333 197 922', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'bingbox'), 'Bingbox Musicbox', 'bingbox-musicbox-225h-d-linh-nam', '225h Đ. Lĩnh Nam, Vĩnh Hưng, Hà Nội, Việt Nam', 'Vĩnh Hưng',
   ST_SetSRID(ST_MakePoint(105.8728793, 20.9847785), 4326)::geography, '+84 835 555 225', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'man-mat-station'), 'Man Mát Station-Music Box', 'man-mat-station-music-box', '28 Ng. 65 P. Nguyễn Đổng Chi, Mỹ Đình 1, Từ Liêm, Hà Nội, Việt Nam', 'Từ Liêm',
   ST_SetSRID(ST_MakePoint(105.7649096, 21.036877), 4326)::geography, '+84 369 295 871', 'ACTIVE'),
  (NULL, 'MiniZone - Game Musicbox', 'minizone-game-musicbox', '264 Ngõ Văn Chương, Văn Miếu - Quốc Tử Giám, Hà Nội, Việt Nam', 'Văn Miếu - Quốc Tử Giám',
   ST_SetSRID(ST_MakePoint(105.8358077, 21.0207124), 4326)::geography, '+84 868 695 197', 'ACTIVE'),
  (NULL, 'MUSIC BOX VŨ TÔNG PHAN', 'music-box-vu-tong-phan', '41 P. Vũ Tông Phan, Khương Đình, Hà Nội 10000, Việt Nam', 'Khương Đình',
   ST_SetSRID(ST_MakePoint(105.8179845, 20.9988225), 4326)::geography, '+84 976 257 623', 'ACTIVE'),
  (NULL, 'Sơn Ca MusicBox Cầu Diễn', 'son-ca-musicbox-cau-dien', '178 Đ. Phú Diễn, Phú Diễn, Hà Nội 129000, Việt Nam', 'Phú Diễn',
   NULL, '+84 333 057 588', 'HIDDEN'),
  (NULL, 'INSTA MUSIC BOX / 코인노래방', 'insta-music-box', '194 Đ. Hoàng Công Chất, Tổ dân phố số 09, Phú Diễn, Hà Nội, Việt Nam', 'Phú Diễn',
   ST_SetSRID(ST_MakePoint(105.7661318, 21.0436885), 4326)::geography, '+84 824 284 855', 'ACTIVE'),
  (NULL, 'SEOUL Musicbox', 'seoul-musicbox', '9 Ng. 66A P. Triều Khúc, Triều Khúc, Thanh Liệt, Hà Nội, Việt Nam', 'Thanh Liệt',
   ST_SetSRID(ST_MakePoint(105.7998684, 20.9837129), 4326)::geography, '+84 867 116 883', 'ACTIVE'),
  (NULL, 'MIX MUSIC BOX 3', 'mix-music-box-3', '48 Ng. 66A P. Triều Khúc, Triều Khúc, Thanh Liệt, Hà Nội, Việt Nam', 'Thanh Liệt',
   ST_SetSRID(ST_MakePoint(105.7989225, 20.9831666), 4326)::geography, '+84 845 951 234', 'ACTIVE'),
  (NULL, 'Vibing MusicBox', 'vibing-musicbox', '4 Ng. 97 P. Triều Khúc, Triều Khúc, Thanh Liệt, Hà Nội 100000, Việt Nam', 'Thanh Liệt',
   ST_SetSRID(ST_MakePoint(105.800763, 20.9834543), 4326)::geography, '+84 865 373 802', 'ACTIVE'),
  (NULL, 'Music Box Hà Thành ( Music Box Học Viện Tài Chính)', 'music-box-ha-thanh-music-box-hoc-vien-tai-chinh', '70 Ng. 1 P. Văn Hội, Đông Ngạc, Hà Nội 10000, Việt Nam', 'Đông Ngạc',
   ST_SetSRID(ST_MakePoint(105.7732775, 21.0769922), 4326)::geography, '+84 389 052 688', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'lici'), 'Lici music box triều khúc', 'lici-music-box-trieu-khuc', '10 Ng. 62 P. Triều Khúc, Triều Khúc, Thanh Liệt, Hà Nội, Việt Nam', 'Thanh Liệt',
   ST_SetSRID(ST_MakePoint(105.7993641, 20.983968), 4326)::geography, '+84 343 505 234', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'muzic-box'), 'Muzic Box Tài Chính, Music Box Tài Chính', 'muzic-box-tai-chinh-music-box-tai-chinh', 'Số 10 Đ. Sông Nhuệ, Đông Ngạc, Hà Nội 100000, Việt Nam', 'Đông Ngạc',
   ST_SetSRID(ST_MakePoint(105.772127, 21.075917), 4326)::geography, '+84 983 937 723', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'lici'), 'Lici Music Box Cổ Nhuế ( Lici Area)', 'lici-music-box-co-nhue-lici-area', '228 Đ. Cổ Nhuế, Đông Ngạc, Hà Nội, Việt Nam', 'Đông Ngạc',
   ST_SetSRID(ST_MakePoint(105.7796102, 21.0643867), 4326)::geography, '+84 915 488 068', 'ACTIVE'),
  (NULL, 'Music Box - Rainbow Noraebang', 'music-box-rainbow-noraebang', 'TTTM Aeonmall, Dương Nội, Hà Nội 10000, Việt Nam', 'Dương Nội',
   ST_SetSRID(ST_MakePoint(105.7515555, 20.990048), 4326)::geography, NULL, 'HIDDEN'),
  (NULL, 'TMT music box', 'tmt-music-box', '1 Ng. 66A P. Triều Khúc, Triều Khúc, Thanh Liệt, Hà Nội 10000, Việt Nam', 'Thanh Liệt',
   ST_SetSRID(ST_MakePoint(105.7998474, 20.9838412), 4326)::geography, '+84 376 266 377', 'ACTIVE'),
  (NULL, 'Funny Box', 'funny-box', '73 P. Triều Khúc, Triều Khúc, Thanh Liệt, Hà Nội 100000, Việt Nam', 'Thanh Liệt',
   ST_SetSRID(ST_MakePoint(105.8001834, 20.983943), 4326)::geography, '+84 977 952 837', 'ACTIVE'),
  (NULL, 'Dream Music Box', 'dream-music-box', '155 Đ. Phú Diễn, Phú Diễn, Hà Nội 11900, Việt Nam', 'Phú Diễn',
   ST_SetSRID(ST_MakePoint(105.7632577, 21.0473729), 4326)::geography, '+84 829 112 233', 'ACTIVE'),
  (NULL, 'Odind music box', 'odind-music-box', '17 Ng. 76 P. Mai Dịch, Phú Diễn, Hà Nội, Việt Nam', 'Phú Diễn',
   ST_SetSRID(ST_MakePoint(105.7757318, 21.0409782), 4326)::geography, '+84 966 008 151', 'ACTIVE'),
  (NULL, 'AILEEX MUSIC BOX & PHOTOBOOTH', 'aileex-music-box-photobooth', '2 Đ. Đức Diễn, Phú Diễn, Hà Nội, Việt Nam', 'Phú Diễn',
   ST_SetSRID(ST_MakePoint(105.7514503, 21.0494321), 4326)::geography, '+84 985 006 593', 'HIDDEN'),
  (NULL, 'SING BOX HN', 'sing-box-hn', 'Tập thể trường múa Việt Nam, Đ. Hồ Tùng Mậu, Phú Diễn, Hà Nội 100000, Việt Nam', 'Phú Diễn',
   ST_SetSRID(ST_MakePoint(105.7758582, 21.0391178), 4326)::geography, '+84 869 976 966', 'ACTIVE'),
  (NULL, 'White Music Box', 'white-music-box', '17lk27 kđt hub, Xuân Phương, Hà Nội 10000, Việt Nam', 'Xuân Phương',
   ST_SetSRID(ST_MakePoint(105.7384991, 21.0406521), 4326)::geography, '+84 877 766 633', 'HIDDEN'),
  (NULL, 'Music Box', 'music-box', 'Ng. 32 P. Đồng Me/4 Đ. Mễ Trì, Từ Liêm, Hà Nội 10000, Việt Nam', 'Từ Liêm',
   ST_SetSRID(ST_MakePoint(105.7786161, 21.0100596), 4326)::geography, '+84 374 599 258', 'ACTIVE'),
  (NULL, 'VIP Music Box', 'vip-music-box', 'XQPQ+PRH, Ng.67 Đ. Phùng Khoang, Đại Mỗ, Hà Nội, Việt Nam', 'Đại Mỗ',
   ST_SetSRID(ST_MakePoint(105.7896144, 20.9868654), 4326)::geography, NULL, 'ACTIVE'),
  (NULL, 'VIBE BOX Music Box', 'vibe-box-music-box', '20 59 P. Nguyễn Văn Trỗi, Hà Đông, Hà Nội 12110, Việt Nam', 'Hà Đông',
   ST_SetSRID(ST_MakePoint(105.785933, 20.9807506), 4326)::geography, '+84 865 558 283', 'ACTIVE'),
  (NULL, 'Karaoke Box KTV', 'karaoke-box-ktv', 'Liền Kề/77 P. An Hòa, Hà Đông, Hà Nội, Việt Nam', 'Hà Đông',
   ST_SetSRID(ST_MakePoint(105.789805, 20.9839065), 4326)::geography, '+84 989 282 655', 'HIDDEN'),
  (NULL, 'Sing Box Phùng Khoang', 'sing-box-phung-khoang', 'Lô 9 P. Phùng Khoang, Đại Mỗ, Hà Nội, Việt Nam', 'Đại Mỗ',
   ST_SetSRID(ST_MakePoint(105.7905395, 20.9869125), 4326)::geography, '+84 793 556 886', 'ACTIVE'),
  (NULL, 'GalaxyOki', 'galaxyoki', '187 P. Nguyễn Văn Trỗi, Hà Đông, Hà Nội 100000, Việt Nam', 'Hà Đông',
   ST_SetSRID(ST_MakePoint(105.7850795, 20.9836579), 4326)::geography, '+84 586 028 899', 'HIDDEN'),
  (NULL, 'Harmony Music Box', 'harmony-music-box', '16 P. Nhổn, Nhổn, Tây Tựu, Hà Nội, Việt Nam', 'Tây Tựu',
   ST_SetSRID(ST_MakePoint(105.732426, 21.0547949), 4326)::geography, '+84 969 793 063', 'ACTIVE'),
  (NULL, 'Music box ICool & Dragon X gaming & Dream billiards', 'music-box-icool-dragon-x-gaming-dream-billiards', '63 P. Nhổn, Nhổn, Xuân Phương, Hà Nội, Việt Nam', 'Xuân Phương',
   ST_SetSRID(ST_MakePoint(105.7317703, 21.0542667), 4326)::geography, '+84 779 242 090', 'ACTIVE'),
  (NULL, 'Pink Music Box Sóc Sơn', 'pink-music-box-soc-son', 'Số 5 P. Lưu Nhân Chú, KĐT, Sóc Sơn, Hà Nội 12200, Việt Nam', 'Sóc Sơn',
   ST_SetSRID(ST_MakePoint(105.8507724, 21.2609173), 4326)::geography, '+84 762 802 222', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'lici'), 'Lici Music Box Hoàng Ngân', 'lici-music-box-hoang-ngan', '50 Ng. 125 Đ. Nguyễn Ngọc Vũ, Yên Hòa, Hà Nội 10000, Việt Nam', 'Yên Hòa',
   ST_SetSRID(ST_MakePoint(105.8087607, 21.00882), 4326)::geography, '+84 944 266 690', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'lici'), 'LiCi Music Box 2', 'lici-music-box-2', '9 P. Nguyễn Ngọc Doãn, Kim Liên, Hà Nội, Việt Nam', 'Kim Liên',
   ST_SetSRID(ST_MakePoint(105.8316636, 21.0074963), 4326)::geography, '+84 946 566 690', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'playik'), 'Playik Music Box & Nintendo Game - Trần Duy Hưng', 'playik-music-box-nintendo-game-tran-duy-hung', '73-75 Đ. Trần Duy Hưng, Trung Hòa Nhân Chính, Quận Cầu Giấy, Hà Nội, Việt Nam', 'Cầu Giấy',
   ST_SetSRID(ST_MakePoint(105.8009863, 21.0115429), 4326)::geography, '+84 865 658 729', 'ACTIVE'),
  (NULL, 'MUSIC ZONE MUSIC BOX', 'music-zone-music-box', 'Parking Zone 4, P, Khu đô thị Vinhomes Smart City, Tây Mỗ, Hà Nội, Việt Nam', 'Tây Mỗ',
   ST_SetSRID(ST_MakePoint(105.7368017, 20.9985879), 4326)::geography, '+84 867 102 400', 'ACTIVE'),
  (NULL, 'LB MUSICBOX & PHOTOBOOTH', 'lb-musicbox-photobooth', '19 Ng. 298 Đ. Ngọc Lâm, Bồ Đề, Hà Nội 10000, Việt Nam', 'Bồ Đề',
   ST_SetSRID(ST_MakePoint(105.8737431, 21.0471696), 4326)::geography, '+84 944 887 777', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'moodi'), 'MOODI MUSIC BOX LONG BIÊN', 'moodi-music-box-long-bien', '156 Đ. Ngọc Lâm, Bồ Đề, Hà Nội 100000, Việt Nam', 'Bồ Đề',
   ST_SetSRID(ST_MakePoint(105.870495, 21.0459683), 4326)::geography, '+84 968 380 291', 'ACTIVE'),
  (NULL, 'COCA Music Box chương mỹ', 'coca-music-box-chuong-my', 'Chương Mỹ, Hà Nội 13400, Việt Nam', 'Chương Mỹ',
   ST_SetSRID(ST_MakePoint(105.7125285, 20.9358363), 4326)::geography, '+84 375 247 869', 'ACTIVE'),
  (NULL, 'Karaoke Royal Ktv', 'karaoke-royal-ktv', '97 Cầu Giấy, Hà Nội 117000, Việt Nam', NULL,
   ST_SetSRID(ST_MakePoint(105.8000138, 21.0311442), 4326)::geography, '+84 987 744 595', 'HIDDEN'),
  ((SELECT id FROM chains WHERE slug = 'muzic-box'), 'MUZIC BOX Trâu Quỳ, Music Box Nông Nghiệp', 'muzic-box-trau-quy-music-box-nong-nghiep', '21 P. Thành Trung, Cửu Việt, Gia Lâm, Hà Nội, Việt Nam', 'Gia Lâm',
   ST_SetSRID(ST_MakePoint(105.9363201, 21.0110239), 4326)::geography, '+84 986 976 716', 'ACTIVE'),
  (NULL, 'Choidii Club', 'choidii-club', '39 P. Vũ Thạnh, Ô Chợ Dừa, Hà Nội 11500, Việt Nam', 'Ô Chợ Dừa',
   ST_SetSRID(ST_MakePoint(105.8258012, 21.0269081), 4326)::geography, '+84 785 757 979', 'ACTIVE'),
  (NULL, 'MECA RECORDING', 'meca-recording', '4 Ng. 38 P. Yên Lãng, Đống Đa, Hà Nội, Việt Nam', 'Đống Đa',
   ST_SetSRID(ST_MakePoint(105.8174212, 21.0131703), 4326)::geography, '+84 886 889 093', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'zspace'), 'ZSpace Music Box - Nguyễn Văn Lộc', 'zspace-music-box-nguyen-van-loc', 'Liền kề 24, Ngõ 2 P. Nguyễn Văn Lộc, Khu đô thị Bắc Hà, Hà Đông, Hà Nội 10000, Việt Nam', 'Hà Đông',
   ST_SetSRID(ST_MakePoint(105.7900503, 20.9830324), 4326)::geography, '+84 1900 3281', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'zspace'), 'ZSpace Việt Nam', 'zspace-viet-nam', 'P. Trung Liệt/116 P. Thái Hà, Đống Đa, Hà Nội 100000, Việt Nam', 'Đống Đa',
   ST_SetSRID(ST_MakePoint(105.8200744, 21.0111018), 4326)::geography, '+84 1900 3281', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'zspace'), 'ZSpace Nguyễn Chí Thanh', 'zspace-nguyen-chi-thanh', '91 Đ. Nguyễn Chí Thanh, Giảng Võ, Hà Nội, Việt Nam', 'Giảng Võ',
   ST_SetSRID(ST_MakePoint(105.8091609, 21.0209851), 4326)::geography, '+84 1900 3281', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'akang'), 'Akang nguyễn khánh toàn', 'akang-nguyen-khanh-toan', '26 Ng. 92 Đ. Nguyễn Khánh Toàn, Nghĩa Đô, Hà Nội, Việt Nam', 'Nghĩa Đô',
   ST_SetSRID(ST_MakePoint(105.8027581, 21.0380107), 4326)::geography, '+84 945 699 191', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'akang'), 'AKang Recording Mai Dịch', 'akang-recording-mai-dich', '203 Ng. 122 P. Mai Dịch, Phú Diễn, Hà Nội, Việt Nam', 'Phú Diễn',
   ST_SetSRID(ST_MakePoint(105.7766043, 21.043001), 4326)::geography, '+84 865 555 122', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'lici'), 'LiCi Music Box Thái Hà (LiCi HyperLab)', 'lici-music-box-thai-ha-lici-hyperlab', 'P. Thái Hà/47 P. Trung Liệt, Đống Đa, Hà Nội 11515, Việt Nam', 'Đống Đa',
   ST_SetSRID(ST_MakePoint(105.8213842, 21.0114109), 4326)::geography, '+84 915 499 068', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'man-mat-station'), 'Man Mát Music Box Đặng Văn Ngữ', 'man-mat-music-box-dang-van-ngu', 'Ng. 4D P. Đặng Văn Ngữ/2 P. Nam Đồng, Kim Liên, Hà Nội, Việt Nam', 'Kim Liên',
   NULL, '+84 374 241 372', 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'man-mat-station'), 'Man Mat Station-cs2', 'man-mat-station-cs2', '28 Ng. 65 P. Nguyễn Đổng Chi, Mỹ Đình 1, Từ Liêm, Hà Nội, Việt Nam', 'Từ Liêm',
   NULL, NULL, 'ACTIVE'),
  ((SELECT id FROM chains WHERE slug = 'zspace'), 'ZSpace Lê Đức Thọ', 'zspace-le-duc-tho', 'Tòa Báo Gia Đình Việt Nam, 02 Đ. Lê Đức Thọ, Từ Liêm, Hà Nội, Việt Nam', 'Từ Liêm',
   ST_SetSRID(ST_MakePoint(105.7704738, 21.0361316), 4326)::geography, '+84 1900 3281', 'CLOSED');

-- Fanpage của quán
INSERT INTO venue_pages (venue_id, page_url)
SELECT v.id, t.page_url FROM venues v JOIN (VALUES
  ('h-zone-music-box-ho-tung-mau', 'https://www.facebook.com/HZone.Musicbox'),
  ('playik-music-box-dich-vong-hau', 'https://www.facebook.com/Playik5dichvonghau/'),
  ('man-mat-music-box-cau-giay', 'https://www.facebook.com/manmatstationhyq'),
  ('ika-music-box', 'https://www.facebook.com/profile.php?id=61558126550642'),
  ('squid-music-box', 'https://www.facebook.com/share/1Hdzgz8eqt/'),
  ('h-zone-music-box-phung-khoang', 'https://www.facebook.com/profile.php?id=61592755495363'),
  ('lici-music-box', 'https://www.facebook.com/share/18GX2BP5qo/'),
  ('chup-chill-music-box-tran-dai-nghia', 'https://www.facebook.com/share/169UvUh3Fv/'),
  ('minizone-game-musicbox', 'https://www.facebook.com/share/19YybhPbZ2/'),
  ('insta-music-box', 'https://www.facebook.com/share/1L1VDpqn4L/'),
  ('seoul-musicbox', 'https://www.facebook.com/profile.php?id=100076103004367'),
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', 'https://www.facebook.com/musicboxhathanh'),
  ('lici-music-box-trieu-khuc', 'https://www.facebook.com/share/1NWjGqy84Q/'),
  ('lici-music-box-co-nhue-lici-area', 'https://www.facebook.com/share/17RyWHSHr8/'),
  ('dream-music-box', 'https://www.facebook.com/profile.php?id=61557874551458'),
  ('odind-music-box', 'https://www.facebook.com/share/1GFwi9ecZq/'),
  ('vibe-box-music-box', 'https://www.facebook.com/share/1CrL8hjdHv/'),
  ('galaxyoki', 'https://www.facebook.com/galaxyoki'),
  ('lici-music-box-hoang-ngan', 'https://www.facebook.com/share/17RQoHwAAr/'),
  ('lici-music-box-2', 'https://www.facebook.com/share/1BptZTT5h1/'),
  ('playik-music-box-nintendo-game-tran-duy-hung', 'https://www.facebook.com/share/16oN2VEVSP/'),
  ('music-zone-music-box', 'https://www.facebook.com/share/17qNweHxFH/'),
  ('lb-musicbox-photobooth', 'https://www.facebook.com/share/1Bxb6C2QFA/'),
  ('moodi-music-box-long-bien', 'https://www.facebook.com/share/1GzmNcLN3H/'),
  ('choidii-club', 'https://www.facebook.com/profile.php?id=61567632900327'),
  ('meca-recording', 'https://www.facebook.com/profile.php?id=61560805942839'),
  ('zspace-viet-nam', 'https://www.facebook.com/ZSpacevietnam'),
  ('zspace-nguyen-chi-thanh', 'https://www.facebook.com/ZSpacevietnam'),
  ('akang-recording-mai-dich', 'https://www.facebook.com/share/1ASYw8ovQr/'),
  ('lici-music-box-thai-ha-lici-hyperlab', 'https://www.facebook.com/profile.php?id=61570963731310'),
  ('zspace-le-duc-tho', 'https://www.facebook.com/ZSpacevietnam')
) AS t (slug, page_url) USING (slug);

-- Giờ mở cửa: mỗi dòng là (quán, các thứ trong tuần, giờ mở, giờ đóng)
INSERT INTO opening_hours (venue_id, weekday, open_time, close_time)
SELECT v.id, d, t.open_time::time, t.close_time::time
FROM venues v JOIN (VALUES
  ('h-zone-music-box-ho-tung-mau', '{1,2,3,4,5}', '12:00', '02:00'),
  ('h-zone-music-box-ho-tung-mau', '{6,7}', '10:00', '02:00'),
  ('si-me-music-box', '{1,2,3,4,5,6,7}', '12:00', '01:00'),
  ('playik-music-box-dich-vong-hau', '{1,2,3,4}', '10:00', '01:30'),
  ('playik-music-box-dich-vong-hau', '{5}', '10:00', '02:00'),
  ('playik-music-box-dich-vong-hau', '{6,7}', '09:00', '02:00'),
  ('man-mat-music-box-cau-giay', '{1,2,3,4,5,6,7}', '10:00', '03:00'),
  ('ika-music-box', '{1,2,3,4,5,6,7}', '09:00', '00:00'),
  ('sol-music-box', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('squid-music-box', '{1,2,3,4,7}', '12:00', '00:30'),
  ('squid-music-box', '{5,6}', '12:00', '02:00'),
  ('so-3-ngo-143-quan-hoa-cau-giay-ha-noi', '{1,2,3,4,5,6,7}', '07:30', '23:30'),
  ('h-zone-music-box-phung-khoang', '{1,2,3,4,5}', '12:00', '03:00'),
  ('h-zone-music-box-phung-khoang', '{6,7}', '10:00', '03:00'),
  ('ss-music-box', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('bingbox-musicbox', '{1,2,3,4,5,6,7}', '09:00', '03:00'),
  ('re-music-box', '{1,2,3,4,5,6,7}', '11:30', '05:30'),
  ('lici-music-box', '{1,2,3,4,5,6,7}', '09:00', '00:00'),
  ('chup-chill-music-box-tran-dai-nghia', '{1,2,3,4,5,6}', '10:00', '05:00'),
  ('chup-chill-music-box-tran-dai-nghia', '{7}', '10:00', '00:00'),
  ('dam-so-musicbox', '{1,2,3,4}', '14:00', '00:00'),
  ('dam-so-musicbox', '{5,6,7}', '12:00', '00:00'),
  ('zspace-le-thanh-nghi-korean-music-box', '{1,2,3,4}', '12:00', '01:00'),
  ('zspace-le-thanh-nghi-korean-music-box', '{5,6,7}', '09:00', '01:00'),
  ('ising-musicbox', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('bingbox-musicbox-225h-d-linh-nam', '{1,2,3,4,5,6,7}', '09:00', '04:00'),
  ('man-mat-station-music-box', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('minizone-game-musicbox', '{1,2,3,4,5,6,7}', '11:00', '00:00'),
  ('music-box-vu-tong-phan', '{1,2,3,4,5,6,7}', '10:00', '23:00'),
  ('son-ca-musicbox-cau-dien', '{1,2,3,4,5}', '10:00', '01:00'),
  ('son-ca-musicbox-cau-dien', '{6,7}', '10:00', '02:00'),
  ('insta-music-box', '{1,2,3,4,5,6,7}', '12:00', '02:00'),
  ('seoul-musicbox', '{1,2,3,4,5,6,7}', '12:30', '02:00'),
  ('mix-music-box-3', '{1,2,3,4,5,6,7}', '09:00', '02:00'),
  ('vibing-musicbox', '{1,2,3,4,5,6,7}', '00:00', '07:00'),
  ('vibing-musicbox', '{1,2,3,4,5,6,7}', '11:00', '00:00'),
  ('music-box-ha-thanh-music-box-hoc-vien-tai-chinh', '{1,2,3,4,5,6,7}', '10:00', '01:00'),
  ('lici-music-box-trieu-khuc', '{1,2,3,4,5,6,7}', '11:00', '04:00'),
  ('muzic-box-tai-chinh-music-box-tai-chinh', '{1,2,3,4,5,6,7}', '11:30', '23:30'),
  ('lici-music-box-co-nhue-lici-area', '{1,2,3,4,5,6,7}', '11:00', '04:00'),
  ('music-box-rainbow-noraebang', '{1,2,3,4,5}', '10:00', '22:00'),
  ('music-box-rainbow-noraebang', '{6,7}', '09:00', '22:00'),
  ('tmt-music-box', '{1,2,3,4,5,6,7}', '09:00', '05:00'),
  ('dream-music-box', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('odind-music-box', '{1,2,3,4,5,6,7}', '00:00', '07:00'),
  ('odind-music-box', '{1,2,3,4,5,6,7}', '09:00', '00:00'),
  ('sing-box-hn', '{1,2,3,4,5,6,7}', '09:00', '03:00'),
  ('white-music-box', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('music-box', '{1,2,4,5,6,7}', '13:30', '00:30'),
  ('music-box', '{3}', '13:30', '00:00'),
  ('vip-music-box', '{1,2,3,4,5,6,7}', '08:00', '22:30'),
  ('vibe-box-music-box', '{1,2,3,4,5,6,7}', '00:00', '06:00'),
  ('vibe-box-music-box', '{1,2,3,4,5,6,7}', '09:00', '00:00'),
  ('karaoke-box-ktv', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('sing-box-phung-khoang', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('galaxyoki', '{1,2,3,4,5}', '10:30', '00:00'),
  ('galaxyoki', '{6,7}', '10:00', '00:00'),
  ('music-box-icool-dragon-x-gaming-dream-billiards', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('pink-music-box-soc-son', '{1,2,3,4,5}', '09:00', '00:00'),
  ('pink-music-box-soc-son', '{6,7}', '09:00', '01:00'),
  ('lici-music-box-hoang-ngan', '{1,2,3,4,5,6,7}', '00:00', '00:00'),
  ('lici-music-box-2', '{1,2,3,4,5,6,7}', '09:00', '00:00'),
  ('playik-music-box-nintendo-game-tran-duy-hung', '{1,2,3,4}', '12:00', '01:00'),
  ('playik-music-box-nintendo-game-tran-duy-hung', '{5,6,7}', '10:00', '01:00'),
  ('music-zone-music-box', '{1,2,3,4,5,6,7}', '10:00', '03:00'),
  ('lb-musicbox-photobooth', '{1,2,3,4,5,6,7}', '10:00', '03:00'),
  ('coca-music-box-chuong-my', '{1,2,3,4,5,6,7}', '13:00', '23:59'),
  ('karaoke-royal-ktv', '{1,2,3,4,5,6,7}', '09:00', '03:00'),
  ('choidii-club', '{1,2,3,4,5,6,7}', '10:00', '00:30'),
  ('akang-nguyen-khanh-toan', '{1,2,3,4,5,6,7}', '10:00', '02:00'),
  ('akang-recording-mai-dich', '{1,2,3,4,5,6,7}', '10:00', '02:00')
) AS t (slug, days, open_time, close_time) USING (slug)
CROSS JOIN LATERAL unnest(t.days::smallint[]) AS d;
-- Chưa nhập giờ (nguồn ghi giờ khác nhau theo ngày nhưng không rõ ngày nào):
--   moodi-music-box-long-bien: 11:00–01:00 | 10:00–01:00 (khác nhau theo ngày, chưa ghi rõ ngày nào)
--   meca-recording: 13:00–00:00 | 10:00–00:00 (khác nhau theo ngày, chưa ghi rõ ngày nào)
--   zspace-music-box-nguyen-van-loc: 12:00–01:00 | 09:00–01:00 (khác nhau theo ngày, chưa ghi rõ ngày nào)
--   zspace-viet-nam: 12:00–00:00 | 09:00–00:00 (khác nhau theo ngày, chưa ghi rõ ngày nào)
--   zspace-nguyen-chi-thanh: 12:00–01:00 | 09:00–01:00 (khác nhau theo ngày, chưa ghi rõ ngày nào)
-- Không có thông tin giờ mở cửa: silk-sonic-music-box-nintendo-game, funny-box, aileex-music-box-photobooth, harmony-music-box, muzic-box-trau-quy-music-box-nong-nghiep, lici-music-box-thai-ha-lici-hyperlab, man-mat-music-box-dang-van-ngu, man-mat-station-cs2, zspace-le-duc-tho

-- Bản ghi trùng: gộp vào quán chính, không xóa
UPDATE venues
SET status = 'MERGED', merged_into_id = (SELECT id FROM venues WHERE slug = 'man-mat-station-music-box')
WHERE slug = 'man-mat-station-cs2';
INSERT INTO audit_log (actor_id, action, entity_type, entity_id, before, after, created_at)
SELECT NULL, 'MERGE_VENUE', 'venue', b.id,
       jsonb_build_object('status', 'ACTIVE'),
       jsonb_build_object('status', 'MERGED', 'merged_into_id', a.id,
                          'score', 0.95, 'signals', '{"address": true, "name": 0.7}'::jsonb),
       '2026-10-13+07'
FROM venues a, venues b
WHERE a.slug = 'man-mat-station-music-box' AND b.slug = 'man-mat-station-cs2';

-- Bảng giá tri ân của Lici (153 Trần Đại Nghĩa), áp dụng từ 2/1/2026, đọc tay từ ảnh trên fanpage
INSERT INTO room_types (venue_id, name, min_capacity, max_capacity)
SELECT v.id, t.name, t.min_c, t.max_c
FROM venues v, (VALUES ('S-Box', 1, 2), ('M-Box', 3, 4), ('L-Box', 5, 7)) AS t (name, min_c, max_c)
WHERE v.slug = 'lici-music-box';

INSERT INTO sources (venue_id, kind, channel, url, content_text, collected_at, result)
SELECT id, 'IMAGE', 'ADMIN_UPLOAD', 'https://www.facebook.com/share/18GX2BP5qo/',
       'Bảng giá tri ân áp dụng từ 2/1/2026 (đọc tay từ ảnh trên fanpage)', '2026-10-12+07', 'CHANGED'
FROM venues WHERE slug = 'lici-music-box';

INSERT INTO price_lists (venue_id, source_id, origin, effective_from, confirmed_at)
SELECT v.id, s.id, 'ADMIN', '2026-01-02', '2026-10-12'
FROM venues v JOIN sources s ON s.venue_id = v.id AND s.kind = 'IMAGE'
WHERE v.slug = 'lici-music-box';

-- Quán đóng cửa lúc 00:00 nên "từ 18h" lưu thành 18:00 - 00:00
INSERT INTO price_rules (price_list_id, room_type_id, day_group, start_time, end_time, price_per_hour)
SELECT pl.id, rt.id, t.days::smallint[], t.s::time, t.e::time, t.price
FROM venues v
JOIN price_lists pl ON pl.venue_id = v.id AND pl.status = 'ACTIVE'
JOIN (VALUES
  ('S-Box', '{1,2,3,4,5,6,7}', '09:00', '12:00',  35000),
  ('S-Box', '{1,2,3,4,5,6,7}', '12:00', '18:00',  54000),
  ('S-Box', '{1,2,3,4}',       '18:00', '00:00',  79000),
  ('S-Box', '{5,6,7}',         '18:00', '00:00',  89000),
  ('M-Box', '{1,2,3,4,5,6,7}', '09:00', '12:00',  34000),
  ('M-Box', '{1,2,3,4,5,6,7}', '12:00', '18:00',  69000),
  ('M-Box', '{1,2,3,4}',       '18:00', '00:00', 102000),
  ('M-Box', '{5,6,7}',         '18:00', '00:00', 109000),
  ('L-Box', '{1,2,3,4,5,6,7}', '09:00', '12:00',  49000),
  ('L-Box', '{1,2,3,4,5,6,7}', '12:00', '18:00',  72000),
  ('L-Box', '{1,2,3,4}',       '18:00', '00:00', 112000),
  ('L-Box', '{5,6,7}',         '18:00', '00:00', 129000)
) AS t (room, days, s, e, price) ON true
JOIN room_types rt ON rt.venue_id = v.id AND rt.name = t.room
WHERE v.slug = 'lici-music-box';

-- Sự kiện đọc được từ fanpage (mỗi sự kiện trỏ tới một nguồn)
WITH ev (slug, type, title, start_date, end_date, end_guessed) AS (VALUES
  ('man-mat-music-box-cau-giay', 'PROMOTION',
   'Đồng giá mọi hạng phòng chỉ từ 35K/giờ (theo fanpage chuỗi, không rõ ngày đăng)',
   date '2026-10-12', date '2026-11-11', true),
  ('vibe-box-music-box', 'PROMOTION',
   'Giảm tới 20%, chỉ từ 29K/giờ (không rõ ngày đăng)',
   date '2026-10-12', date '2026-11-11', true),
  ('playik-music-box-nintendo-game-tran-duy-hung', 'TEMP_CLOSED',
   'Tạm đóng cửa để sửa chữa, nâng cấp cơ sở vật chất',
   date '2026-09-29', date '2026-10-03', false)
), src AS (
  INSERT INTO sources (venue_id, kind, channel, url, content_text, collected_at, result)
  SELECT v.id, 'POST', 'ADMIN_UPLOAD', p.page_url, ev.title, '2026-10-12+07', 'CHANGED'
  FROM ev JOIN venues v USING (slug) LEFT JOIN venue_pages p ON p.venue_id = v.id
  RETURNING id, venue_id, content_text
)
INSERT INTO events (venue_id, source_id, type, title, start_date, end_date, end_guessed)
SELECT v.id, src.id, ev.type, ev.title, ev.start_date, ev.end_date, ev.end_guessed
FROM ev JOIN venues v USING (slug) JOIN src ON src.venue_id = v.id AND src.content_text = ev.title;
