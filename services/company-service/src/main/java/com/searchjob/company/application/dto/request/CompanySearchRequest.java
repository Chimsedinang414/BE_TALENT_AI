package com.searchjob.company.application.dto.request;

public class CompanySearchRequest {
    private String name;

    private Long industryId;

    private Long locationId;

    private Integer minSize;

    private Integer maxSize;

    private int page = 0;

    private int size = 10;

    public String getName() { return name; }
    public void setName(String value) { this.name = value; }

    public Long getIndustryId() { return industryId; }
    public void setIndustryId(Long value) { this.industryId = value; }

    public Long getLocationId() { return locationId; }
    public void setLocationId(Long value) { this.locationId = value; }

    public Integer getMinSize() { return minSize; }
    public void setMinSize(Integer value) { this.minSize = value; }

    public Integer getMaxSize() { return maxSize; }
    public void setMaxSize(Integer value) { this.maxSize = value; }

    public int getPage() { return page; }
    public void setPage(int value) { this.page = value; }

    public int getSize() { return size; }
    public void setSize(int value) { this.size = value; }
}
