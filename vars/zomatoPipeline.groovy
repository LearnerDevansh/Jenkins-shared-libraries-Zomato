def call(Map config = [:]) {
    pipeline {
        parameters {
            choice(
                name: 'ENV',
                choices: ['dev', 'stage', 'prod'],
                description: 'Select deployment environment'
            )
        }
        agent any

        tools {
            jdk 'jdk17'
            nodejs 'node23'
        }

        environment {
            SCANNER_HOME =
            IMAGE_NAME = "${env.BUILD_NUMBER}"
            DOCKER_USER = "sh21'}"
            IMAGE_TAG = "${env.BUILD_NUMBER}"
            KUBE_CONFIG = [
        }

        stages {
            stage('Pipeline
                steps {
                    script
                        env.PIPELINE_TYPE = env.JOB_NAME.contains('cd') ? 'CD' : 'CI'
                        echE} pipeline"
                    }
                }
            }

            stage('Clean Workspace') {
                steps {
                    cleanWs()
                }
            }

            stage('Prepare Environment') {
                steps {
                    script {
                        envE}-${params.ENV}"
                        echo "Namespace: ${env.NAMESPACE}"
                    }
                }
            }

            stage('Checkout
                steps {
                    checkou
                }
            }

            stage('SonarQub
                when {
                    expressI' }
                }
                steps {
                    withSonarQubeEnv('sonar-server') {
                        sh
                            $SCANNER_HOME/bin/sonar-scanner \

                            -Dsonar.projectKey=zomato
                        '''
                    }
                }
            }

            stage('Quality Gate') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    waitForue,
                        credentialsId: 'Sonar-token'
                }
            }

            stage('Install Dependencies') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    sh 'npm
                }
            }

            stage('Unit Tes
                when {
                    expressI' }
                }
                steps {
                    sh 'npm test'
                }
            }

            stage('Integration Testing') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    sh 'npm
                }
            }

            stage('End-to-E
                when {
                    expressI' }
                }
                steps {
                    sh 'npm run test:e2e'
                }
            }

            stage('OWASP Scan') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    depende
                        additionalArguments: '--scan ./ --disableYarnAudit
--disableNodeAudit -n',
                        odcInstallation: 'DP-Check'
                    )
                    dependencyCheckPublisher(
                        patport.xml'
                    )
                }
            }

            stage('Trivy Scan') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    sh 'tri
                }
            }

            stage('Build Do
                when {
                    expressI' }
                }
                steps {
                    sh 'trivy fs --exit-code 1 --severity HIGH,CRITICAL .'
                }
            }

            stage('Push Docker Image') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    withDococker', url:'https://index.docker.io/v1/') {
                        sh
                            docker tag ${IMAGE_NAME}
${DOCKER_USER}/${IMAGE_NAME
                            docker push ${DOCKER_USER}/${IMAGE_NAME}:${IMAGE_TAG}
                        '''
                    }
                }
            }

            stage('Deploy Monitoring Tools') {
                when {
                    expression { env.PIPELINE_TYPE == 'CD' }
                }
                steps {
                    script
                        withKubeConfig(KUBE_CONFIG) {

                                helm upgrade --install prometheus
./monitoring/prometheus \
                                    --namespace monitoring \

                                helm upgrade --install grafana ./monitoring/grafana \
                           ng \
                                    --create-namespace

                        }
                    }
                }
            }

            stage('Deploy L
                when {
                    expressD' }
                }
                steps {
                    script {
                        wit
                            sh '''
                           lasticsearch./logging/elasticsearch \
                           \
                                    --create-namespace
                           ibana ./logging/kibana \
                                    --namespace logging \

                                helm upgrade --install fluentd ./logging/fluentd \
                           \
                                    --create-namespace

                        }
                    }
                }
            }

            stage('Deploy w
                when {
                    expressD' }
                }
                steps {
                    script {
                        int? 80 :
                                   params.ENV == 'stage' ? 4000 : 3000

                        withKubeConfig(KUBE_CONFIG) {

                                helm upgrade --install ${IMAGE_NAME} ./helm \\
                           } \\
                                --create-namespace \\
                           {DOCKER_USER}/${IMAGE_NAME}\\
                           TAG} \\
                                --set service.port=${port}

                        }
                    }
                }
            }
        }

        post {
            success {
                echo '✅ Deployment Successful'
            }
            failure {
                echo '❌ De
            }
        }
    }
}