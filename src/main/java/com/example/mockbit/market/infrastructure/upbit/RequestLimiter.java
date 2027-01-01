package com.example.mockbit.market.infrastructure.upbit;

import java.time.Duration;
import java.util.function.LongSupplier;

/**
 * 바깥으로 보내는 요청 사이를 일정하게 띄운다. 자리가 찰 때는 차례가 올 때까지 잠깐 기다린다.
 * <p>
 * '1초에 몇 번'으로 묶어서 보내면 안 된다. 보낸 시각은 흩어져 있어도 가는 길의 지연이 제각각이라 받는 쪽에는 한 초에 몰려
 * 도착할 수 있고, 그러면 한도를 넘긴 것으로 거절당한다(실제로 그랬다). 그래서 요청을 고르게 띄워 보낸다.
 */
final class RequestLimiter {

    /** 기다리는 방법. 테스트에서는 실제로 자지 않고 시간을 흘려보낸다. */
    interface Sleeper {
        void sleep(long nanos) throws InterruptedException;
    }

    private final long intervalNanos;
    private final LongSupplier nanoTime;
    private final Sleeper sleeper;
    /** 다음 요청을 보낼 수 있는 가장 이른 시각 */
    private long nextSlot;

    /**
     * @param interval 요청과 요청 사이에 두는 시간
     */
    RequestLimiter(Duration interval) {
        this(interval, System::nanoTime, nanos -> Thread.sleep(nanos / 1_000_000, (int) (nanos % 1_000_000)));
    }

    RequestLimiter(Duration interval, LongSupplier nanoTime, Sleeper sleeper) {
        this.intervalNanos = interval.toNanos();
        this.nanoTime = nanoTime;
        this.sleeper = sleeper;
        this.nextSlot = nanoTime.getAsLong();
    }

    /**
     * 요청 하나를 보낼 차례를 얻는다. 차례가 지금이 아니면 그때까지 기다렸다가 돌아온다.
     *
     * @param maxWait 기다릴 수 있는 가장 긴 시간
     * @return 차례를 얻었으면 true. maxWait보다 오래 기다려야 하면 기다리지 않고 false, 기다리다 깨도 false.
     */
    boolean tryAcquire(Duration maxWait) {
        long waitNanos;
        synchronized (this) {
            long now = nanoTime.getAsLong();
            long slot = nextSlot - now > 0 ? nextSlot : now;
            waitNanos = slot - now;
            if (waitNanos > maxWait.toNanos()) {
                return false;
            }
            nextSlot = slot + intervalNanos;
        }
        if (waitNanos > 0) {
            try {
                sleeper.sleep(waitNanos);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    /**
     * 지금부터 duration 동안은 새 차례를 주지 않는다. 받는 쪽이 한도에 닿았다고 알려 왔을 때 쓴다.
     */
    synchronized void pause(Duration duration) {
        long until = nanoTime.getAsLong() + duration.toNanos();
        if (until - nextSlot > 0) {
            nextSlot = until;
        }
    }
}
