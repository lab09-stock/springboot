pipeline {
    agent { label 'stockflow' }

    options {
        disableConcurrentBuilds()
        timeout(time: 30, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '10'))
    }

    stages {
        stage('Testes Java e build') {
            steps {
                script {
                    if (isUnix()) {
                        sh 'node ci/verify.mjs java'
                    } else {
                        bat 'node ci/verify.mjs java'
                    }
                }
            }
            post {
                always {
                    junit 'target/surefire-reports/TEST-*.xml'
                }
            }
        }

        stage('Testes HTTP com Node.js') {
            steps {
                script {
                    if (isUnix()) {
                        sh 'node ci/verify.mjs http'
                    } else {
                        bat 'node ci/verify.mjs http'
                    }
                }
            }
            post {
                always {
                    junit 'target/node-tests.xml'
                }
            }
        }

        stage('Arquivar JAR') {
            steps {
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }
    }
}
