-- 샘플 입력 직후 실행. 모든 문장은 읽기 전용이며 반복 실행할 수 있다.
-- 1. JDBC 연결용 조회: 정확히 한 행, 수량 10.
SELECT 수량
FROM 재고
WHERE 기계ID = 101 AND 상품ID = 201;

-- 2. 배치된 조합: (101,201)=10, (101,202)=0, (102,201)=4.
SELECT m.매장명, k.기계ID, k.기계이름, s.상품ID, s.상품명, r.수량
FROM 재고 r
JOIN 기계 k ON k.기계ID = r.기계ID
JOIN 매장 m ON m.매장ID = k.매장ID
JOIN 상품 s ON s.상품ID = r.상품ID
ORDER BY k.기계ID, s.상품ID;

-- 3. 미배치 조합 (102,202): 0행. 두 번째 조회의 재고 0개인 행과 구분한다.
SELECT 기계ID, 상품ID, 수량
FROM 재고
WHERE 기계ID = 102 AND 상품ID = 202;

-- 4. 샘플 기간: 101은 플레이 1회·매출 1000, 102는 플레이 0회·매출 0.
SELECT k.기계ID, COUNT(p.기록ID) AS 플레이횟수,
       COALESCE(SUM(p.실제지불금액), 0) AS 매출
FROM 기계 k
LEFT JOIN 플레이기록 p ON p.기계ID = k.기계ID
  AND p.플레이일시 >= DATE '2026-11-01'
  AND p.플레이일시 <  DATE '2026-11-02'
GROUP BY k.기계ID
ORDER BY k.기계ID;
