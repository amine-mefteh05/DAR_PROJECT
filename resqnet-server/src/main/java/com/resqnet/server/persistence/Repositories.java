package com.resqnet.server.persistence;

/** Groups the stateless repositories (manual dependency injection). */
public record Repositories(CenterRepository centers, OperatorRepository operators, TeamRepository teams,
                           IncidentRepository incidents, AssignmentRepository assignments, HistoryRepository history,
                           MutualAidRepository mutualAid, EventRepository events, StatsRepository stats) {

    public static Repositories create() {
        return new Repositories(new CenterRepository(), new OperatorRepository(), new TeamRepository(),
                new IncidentRepository(), new AssignmentRepository(), new HistoryRepository(),
                new MutualAidRepository(), new EventRepository(), new StatsRepository());
    }
}
