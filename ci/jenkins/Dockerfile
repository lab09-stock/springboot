FROM jenkins/jenkins:lts-jdk21

RUN jenkins-plugin-cli --plugins workflow-aggregator github-branch-source junit scm-filter-branch-pr
COPY --chown=jenkins:jenkins stockflow-ci.xml /usr/share/jenkins/ref/jobs/stockflow-ci/config.xml
