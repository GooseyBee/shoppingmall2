package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.point.PointService;

/** No outbound adapters, Spring beans or shared customer state. */
final class AgentLab {
    /** 비교에 쓰는 고정 영수증 한 장(상품값·할인·적립금·배송비·합계·적립금 배분·상태). */
    record Receipt(int product, int discount, int points, int shipping, int total, List<Integer> shares, String status) {}
    /**
     * 고정 기준 영수증과 시나리오(NORMAL·DRIFT·POLICY·ALLOCATION)별 후보 영수증을 칸마다 비교함.
     * 다른 칸은 발견(Finding)으로, 두 영수증과 비교 결과는 facts로 보고서에 담음.
     */
    static void compare(Report r,String scenario) {
        var old = new Receipt(62000,5000,1000,3000,59000,List.of(501,499),"PAID");
        var next = switch (scenario) {
            case "NORMAL" -> old;
            case "DRIFT" -> new Receipt(62000,5000,1000,3000,59100,old.shares,"PAID");
            case "POLICY","ALLOCATION" -> new Receipt(62000,5000,1000,3000,59000,List.of(500,500),"PAID");
            case "SHIPPING" -> new Receipt(62000,5000,1000,0,56000,old.shares,"PAID");   // ◆ preset: 새 버전이 배송비를 빼먹음
            case "STATUS" -> new Receipt(62000,5000,1000,3000,59000,old.shares,"PENDING");   // ◆ preset: 결제 뒤 상태가 그대로
            default -> throw ApiException.badRequest("SCENARIO","비교 시나리오를 선택하세요");
        };
        r.facts.put("고정 기준",old);
        r.facts.put("고정 후보",next);
        var a = List.of(old.product,old.discount,old.points,old.shipping,old.total,old.shares,old.status);
        var b = List.of(next.product,next.discount,next.points,next.shipping,next.total,next.shares,next.status);
        var fields = List.of("PRODUCT","DISCOUNT","POINTS","SHIPPING","TOTAL","ALLOCATION","STATUS");
        for(int i=0;i<a.size();i++) {
            if (a.get(i).equals(b.get(i))) continue;
            boolean intended = i==5 && scenario.equals("POLICY");
            r.findings.add(new Finding(null,fields.get(i),intended ? "INFO" : i==5 ? "REVIEW" : "HIGH",
                    a.get(i) + " → " + b.get(i) + " · 결제 차액 " + (next.total-old.total),
                    intended ? "고정 정책 변경과 일치" : i==5 ? "배분 순서 검토" : "배포 보류 권고"));
        }
        r.facts.put("비교",r.findings.isEmpty() ? "일치" : "차이 발견");
    }

    /** 모의 실행 중 생긴 일 하나(시각·누가·내용). */
    record Event(Instant at,String actor,String detail) {}
    /** 모의 주문 시험 결과 묶음(요청 수·동시 최대·판매·남은 재고·초과 판매·중복 결제·차이·처리 속도·응답 시간·감지 시간·증거·사건 순서). */
    record Trial(int requests,int peak,int sold,int remaining,int oversold,int duplicatePayments,
                 int stockDifference,int pointDifference,int duplicateRefunds,double requestsPerSecond,
                 long p95Micros,long p99Micros,long detectionMicros,OrderEvidence.Snapshot snapshot,
                 Integer providerAmount,List<Event> timeline) {}

    /**
     * 합성 고객 1000명이 재고 10개를 동시에 사는 장면을 서버 안에서만 흉내 내고 결과(Trial)를 돌려줌.
     * fault가 true면 결제 응답이 유실된 경우로 만들어, 증거 점검(OrderEvidence)이 문제를 찾는 데 걸린 시간도 잼.
     */
    static Trial simulate(boolean fault) { return simulate(fault ? "LOSS" : "NORMAL"); }

    /** 합성 고장 종류(preset ◆ 시험용 고정값): 이름 → 마지막 사건 글. NORMAL은 고장 없음 */
    static final Map<String,String> FAULTS = new LinkedHashMap<>(Map.of(
            "NORMAL","응답 수신","LOSS","응답 유실","DOUBLE","같은 결제 두 번 승인","AMOUNT","승인 금액 100원 적음",
            "POINT","부분 반품 · 적립금 복원 빠짐","STOCK","송장 수량과 출고 이력 다름","STATE","승인됐지만 수납 상태 미반영"));

    /**
     * 고장 종류(kind)마다 주문 한 건의 증거 스냅숏을 만듦(◆ 시험용 고정값). 점검(inspect) 결과가 종류마다 다르게 나오도록
     * 한 칸씩만 어긋나게 함: LOSS 응답 대기, DOUBLE 승인 2번, AMOUNT 금액, POINT 복원 누락, STOCK 출고 차이, STATE 수납 상태
     */
    static OrderEvidence.Snapshot faultSnapshot(String kind,long approvedAmount,long allocated) {
        return switch (kind) {
            case "LOSS" -> new OrderEvidence.Snapshot(null,59000,0,0,false,true,false,1,1000,allocated,1000,0,0,0);
            case "DOUBLE" -> new OrderEvidence.Snapshot(null,59000,59000,2,true,false,true,0,1000,allocated,1000,0,0,0);
            case "AMOUNT" -> new OrderEvidence.Snapshot(null,59000,58900,1,true,false,true,0,1000,allocated,1000,0,0,0);
            case "POINT" -> new OrderEvidence.Snapshot(null,59000,59000,1,true,false,true,0,1000,allocated,1000,500,0,0);
            case "STOCK" -> new OrderEvidence.Snapshot(null,59000,59000,1,true,false,true,0,1000,allocated,1000,0,0,1);
            case "STATE" -> new OrderEvidence.Snapshot(null,59000,59000,1,false,true,false,0,1000,allocated,1000,0,0,0);
            default -> new OrderEvidence.Snapshot(null,59000,approvedAmount,1,true,false,true,0,1000,allocated,1000,0,0,0);
        };
    }

    /** 합성 고객 1000명 동시 주문을 흉내 내고, 고장 종류(kind)대로 첫 주문의 증거를 만들어 점검함 */
    static Trial simulate(String kind) {
        if (!FAULTS.containsKey(kind)) throw ApiException.badRequest("CONFIRM_TWIN","합성 시나리오를 확인하세요");
        var ids = new ArrayList<>(IntStream.range(0,1000).boxed().toList());
        Collections.shuffle(ids,new Random(1225));
        var stock = new AtomicInteger(10);
        var wallet = new AtomicInteger(5000);
        var active = new AtomicInteger();
        var peak = new AtomicInteger();
        var approvals = new ConcurrentHashMap<Integer,Integer>();
        var sales = new AtomicInteger();
        var paymentCalls = new AtomicInteger();
        var times = new long[ids.size()];
        var start = new CountDownLatch(1);
        var events = new ArrayList<Event>();
        long began;
        try (var pool = Executors.newFixedThreadPool(16)) {
            var jobs = new ArrayList<Future<?>>();
            for (int id : ids) {
                jobs.add(pool.submit(() -> {
                    start.await();
                    long t = System.nanoTime();
                    peak.accumulateAndGet(active.incrementAndGet(),Math::max);
                    try {
                        int slot = stock.getAndUpdate(n -> Math.max(0,n-1));
                        if (slot>0) {
                            boolean member = slot%2==0;
                            if (member && wallet.getAndAdd(-1000)<1000) throw new IllegalStateException("합성 잔액 부족");
                            if (slot==10) {
                                events.add(new Event(Instant.now(),"CUSTOMER","합성 회원 주문"));
                                events.add(new Event(Instant.now(),"SYSTEM","재고 확보 · 적립금 사용"));
                            }
                            // Retried client requests share the same payment key.
                            for (int attempt=0;attempt<2;attempt++) {
                                approvals.computeIfAbsent(slot,key -> {
                                    paymentCalls.incrementAndGet();
                                    return member ? 59000 : 60000;
                                });
                            }
                            sales.incrementAndGet();
                            if (slot==10) {
                                events.add(new Event(Instant.now(),"SYSTEM","모의 승인"));
                                events.add(new Event(Instant.now(),"SYSTEM",FAULTS.get(kind)));
                            }
                        }
                    } finally {
                        active.decrementAndGet();
                        times[id]=(System.nanoTime()-t)/1000;
                    }
                    return null;
                }));
            }
            began=System.nanoTime();
            start.countDown();
            for (var job : jobs) job.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
        long nanos=System.nanoTime()-began;
        Arrays.sort(times);
        var shares=PointService.allocate(1000,new int[]{30000,30000});
        var snapshot=faultSnapshot(kind,approvals.get(10),Arrays.stream(shares).sum());
        var check = new Report();
        snapshot.inspect(check);
        long detection=0;
        if (!check.findings.isEmpty()) {
            Instant now=Instant.now();
            detection=java.time.Duration.between(events.getLast().at,now).toNanos()/1000;
            events.add(new Event(now,"AI",check.findings.getFirst().code()));
        }
        // Separate cancellation fixture. Replay the same partial return twice.
        var refunds = new HashMap<String,Integer>();
        var restored = new AtomicInteger();
        var restocked = new AtomicInteger();
        var refundCalls = new AtomicInteger();
        for (int i=0;i<2;i++) {
            refunds.computeIfAbsent("RETURN-1",key -> {
                restored.addAndGet(shares[0]);
                restocked.incrementAndGet();
                refundCalls.incrementAndGet();
                return 30000-shares[0];
            });
        }
        return new Trial(times.length,peak.get(),sales.get(),stock.get(),Math.max(0,sales.get()-10),
                paymentCalls.get()-sales.get(),Math.abs(10-sales.get()-stock.get())+Math.abs(1-restocked.get()),
                Math.abs(wallet.get())+Math.abs(restored.get()-shares[0]),refundCalls.get()-1,1e9*times.length/nanos,times[949],times[989],detection,snapshot,approvals.get(10),events);
    }
}
