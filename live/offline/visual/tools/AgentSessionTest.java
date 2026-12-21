package com.pocketharness.live;

import java.util.*;
import com.pocketharness.live.AgentSession.State;
import com.pocketharness.live.AgentSession.Ticket;

public final class AgentSessionTest {
    private static final class Time implements AgentSession.Clock {
        long ms;
        public long now() { return ms; }
    }

    public static void main(String[] args) {
        if (!AgentSessionTest.class.desiredAssertionStatus()) throw new AssertionError("Enable -ea");
        // 3 live phases x 7 terminal reasons plus replacement from each phase.
        int sequences = 0;
        for (int phase = 0; phase < 3; phase++) {
            for (State reason : Arrays.asList(State.COMPLETED, State.FAILED, State.CANCELLED,
                    State.EXPIRED, State.LOCKED, State.PROVIDER_CHANGED, State.CLOSED, State.RUNNING)) {
                Time clock = new Time();
                AgentSession s = new AgentSession(clock);
                assert s.state() == State.IDLE && !s.current(null);
                Ticket start = s.begin("Find a park", true);
                Ticket fixed = s.correct(start, "nearby");
                Ticket q = s.ask(fixed, "Which area?");
                assert s.question().equals("Which area?") && !s.current(start);
                Ticket t = s.answer(q, "north");
                assert s.goal().equals("Find a park") && s.constraints().equals("nearby\nnorth");
                assert s.question().isEmpty() && s.answer(q, "late") == null;
                if (phase == 1) t = s.ask(t, "Which day?");
                if (phase == 2) t = s.review(t);
                assert t.taskId == start.taskId && t.revision == (phase == 0 ? 4 : 5);
                assert !s.end(t, State.RUNNING);
                if (reason == State.RUNNING) {
                    Ticket replacement = s.begin("Find a cafe", false);
                    assert replacement.taskId != t.taskId && replacement.revision == 1;
                    assert s.goal().equals("Find a cafe");
                } else if (reason == State.EXPIRED) clock.ms = 90000;
                else assert s.end(t, reason);
                assert s.state() == reason && !s.current(t) && !s.end(t, State.CANCELLED);
                assert s.constraints().isEmpty() && s.question().isEmpty();
                if (reason != State.RUNNING) assert s.ticket() == null && s.goal().isEmpty();
                sequences++;
            }
        }
        Time clock = new Time();
        AgentSession s = new AgentSession(clock);
        Ticket t = s.begin("Test", false);
        clock.ms = 80000;
        Ticket q = s.ask(t, "Which day?");
        assert s.waitMillis(q)==90000;
        clock.ms += 89999;
        t = s.answer(q, "today");
        clock.ms += 9999;
        assert s.current(t);
        clock.ms++;
        assert !s.current(t);
        t = s.begin("Test", false);
        clock.ms--;
        assert !s.current(t) && s.state() == State.EXPIRED;
        t = s.begin("Draft", true);
        clock.ms += 80000;
        q = s.ask(t, "Which title?");
        assert s.waitMillis(q)==10000;
        clock.ms += 10000;
        assert s.waitMillis(q)==0 && s.state()==State.EXPIRED;
        assert s.answer(q,"too late")==null;
        for (int seed = 0; seed < 100; seed++) {
            List<Ticket> obsolete = new ArrayList<>();
            Ticket first = s.begin("First", false);
            obsolete.add(first);
            obsolete.add(s.ask(first, "Which day?"));
            Ticket next = s.begin("Next", true);
            obsolete.add(next);
            obsolete.add(s.review(next));
            Ticket live = s.correct(s.ticket(), "Monday");
            Collections.shuffle(obsolete, new Random(seed));
            for (Ticket stale : obsolete) {
                assert !s.current(stale) && s.answer(stale,"late") == null;
                assert s.ask(stale,"Late?") == null && s.review(stale) == null;
                assert s.correct(stale,"late") == null && !s.end(stale,State.CANCELLED);
                assert s.current(live) && s.constraints().equals("Monday");
            }
        }
        for (int seed=0; seed<100; seed++) stopSchedule(seed);
        for (int i=0; i<20; i++) {
            Ticket question=s.ask(s.begin("Draft",true),"Which item?");
            if(i%2==0) assert s.end(question,State.CANCELLED);
            else assert s.answer(question,"first")!=null;
            clock.ms+=250+i*17;
            assert s.answer(question,"late")==null && s.correct(question,"late")==null;
            if(i%2==0) assert s.state()==State.CANCELLED;
            else assert s.constraints().equals("first");
        }
        assert sequences == 24;
        System.out.println("AgentSession: 24 transitions, 100 shuffled callbacks, 100 stop schedules and 20 late replies passed");
    }

    private static void stopSchedule(int seed) {
        Time clock=new Time();
        AgentSession owner=new AgentSession(clock);
        List<Ticket> pending=new ArrayList<>();
        pending.add(owner.begin("Original",seed%2==0));
        if(seed%4>=1) pending.add(owner.ask(owner.ticket(),"Which day?"));
        if(seed%4>=2) pending.add(owner.answer(owner.ticket(),"Tuesday"));
        if(seed%4==3) pending.add(owner.review(owner.ticket()));
        clock.ms=seed*173;
        assert owner.end(owner.ticket(),State.CANCELLED);
        Ticket replacement=seed%8<4 ? owner.begin("Replacement",false) : null;
        Collections.shuffle(pending,new Random(seed));
        for(Ticket stale:pending) {
            assert !owner.current(stale) && owner.review(stale)==null;
            assert owner.answer(stale,"late")==null && owner.correct(stale,"late")==null;
            assert !owner.end(stale,State.COMPLETED);
        }
        if(replacement==null) assert owner.state()==State.CANCELLED && owner.goal().isEmpty();
        else assert owner.current(replacement) && owner.goal().equals("Replacement");
    }
}
