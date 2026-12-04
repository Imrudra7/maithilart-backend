package in.maithilart.batch.dto.response;

public class JobSummaryResponse {

    private long totalJobs;
    private long queryJobs;
    private long beanJobs;
    private long activeSchedules;
    private long activeJobs;

    public JobSummaryResponse() {
    }

    public JobSummaryResponse(long totalJobs, long queryJobs, long beanJobs, long activeSchedules, long activeJobs) {
        this.totalJobs = totalJobs;
        this.queryJobs = queryJobs;
        this.beanJobs = beanJobs;
        this.activeSchedules = activeSchedules;
        this.activeJobs = activeJobs;
    }

    public long getTotalJobs() {
        return totalJobs;
    }

    public void setTotalJobs(long totalJobs) {
        this.totalJobs = totalJobs;
    }

    public long getQueryJobs() {
        return queryJobs;
    }

    public void setQueryJobs(long queryJobs) {
        this.queryJobs = queryJobs;
    }

    public long getBeanJobs() {
        return beanJobs;
    }

    public void setBeanJobs(long beanJobs) {
        this.beanJobs = beanJobs;
    }

    public long getActiveSchedules() {
        return activeSchedules;
    }

    public void setActiveSchedules(long activeSchedules) {
        this.activeSchedules = activeSchedules;
    }

    public long getActiveJobs() {
        return activeJobs;
    }

    public void setActiveJobs(long activeJobs) {
        this.activeJobs = activeJobs;
    }
}
