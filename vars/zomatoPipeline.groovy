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
            SCANNER_HOME = 'C:\\Sonarqube_scanner\\sonar-scanner-7.1.0.4889-windows-x64'
            IMAGE_NAME = "${env.BUILD_NUMBER}"
            DOCKER_USER = 'Devansh21'
            IMAGE_TAG = "${env.BUILD_NUMBER}"
            KUBE_CONFIG = '/tmp/kubeconfig'
            SONAR_TOKEN = credentials('Sonar-token') // This will inject the token from Jenkins credentials
        }

        stages {
            stage('Set Pipeline Type') {
                steps {
                    script {
                        env.PIPELINE_TYPE = env.JOB_NAME.contains('cd') ? 'CD' : 'CI'
                        echo "Pipeline type: ${env.PIPELINE_TYPE}"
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
                        env.NAMESPACE = params.ENV
                        echo "Environment: ${params.ENV}"
                        echo "Namespace: ${env.NAMESPACE}"
                    }
                }
            }

            stage('Checkout Source') {
                steps {
                    checkout scm
                }
            }

            stage('SonarQube Analysis') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    withSonarQubeEnv('MySonarQube') {
                        // Using 'bat' because Jenkins controller runs on Windows,
                        // calling 'wsl' to run the Linux scanner on the workspace files.
                        bat '''
                wsl -d Ubuntu-24.04 -- bash -c "~/sonar-scanner-6.2.1.4610-linux-x64/bin/sonar-scanner -Dsonar.projectKey=zomato -Dsonar.sources=."
            '''
                    }
                }
            }

            stage('Quality Gate') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    waitForQualityGate abortPipeline: true, credentialsId: 'Sonar-token'
                }
            }

            stage('Install Dependencies') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    sh 'npm install'
                }
            }

            stage('Unit Tests') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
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
                    sh 'npm run test:integration'
                }
            }

            stage('End-to-End Testing') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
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
                    dependencyCheck additionalArguments: '--scan ./ --disableYarnAudit --disableNodeAudit -n', odcInstallation: 'DP-Check'
                    dependencyCheckPublisher pattern: 'dependency-check-report.xml'
                }
            }

            stage('Trivy Scan') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    sh 'trivy fs --exit-code 1 --severity HIGH,CRITICAL .'
                }
            }

            stage('Build Docker Image') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    sh "docker build -t ${DOCKER_USER}/${IMAGE_NAME}:${IMAGE_TAG} ."
                }
            }

            stage('Push Docker Image') {
                when {
                    expression { env.PIPELINE_TYPE == 'CI' }
                }
                steps {
                    withDockerRegistry(credentialsId: 'docker-creds', url: 'https://index.docker.io/v1/') {
                        sh "docker push ${DOCKER_USER}/${IMAGE_NAME}:${IMAGE_TAG}"
                    }
                }
            }

            stage('Deploy Monitoring Tools') {
                when {
                    expression { env.PIPELINE_TYPE == 'CD' }
                }
                steps {
                    script {
                        withKubeConfig([credentialsId: 'kubeconfig']) {
                            sh '''
                                helm upgrade --install prometheus ./monitoring/prometheus \
                                    --namespace monitoring \
                                    --create-namespace
                                helm upgrade --install grafana ./monitoring/grafana \
                                    --namespace monitoring \
                                    --create-namespace
                            '''
                        }
                    }
                }
            }

            stage('Deploy Logging Stack') {
                when {
                    expression { env.PIPELINE_TYPE == 'CD' }
                }
                steps {
                    script {
                        withKubeConfig([credentialsId: 'kubeconfig']) {
                            sh '''
                                helm upgrade --install elasticsearch ./logging/elasticsearch \
                                    --namespace logging \
                                    --create-namespace
                                helm upgrade --install kibana ./logging/kibana \
                                    --namespace logging \
                                    --create-namespace
                                helm upgrade --install fluentd ./logging/fluentd \
                                    --namespace logging \
                                    --create-namespace
                            '''
                        }
                    }
                }
            }

            stage('Deploy Application') {
                when {
                    expression { env.PIPELINE_TYPE == 'CD' }
                }
                steps {
                    script {
                        def port = params.ENV == 'dev' ? 80 : (params.ENV == 'stage' ? 4000 : 3000)
                        withKubeConfig([credentialsId: 'kubeconfig']) {
                            sh """
                                helm upgrade --install ${IMAGE_NAME} ./helm \
                                    --namespace ${env.NAMESPACE} \
                                    --create-namespace \
                                    --set image.repository=${DOCKER_USER}/${IMAGE_NAME} \
                                    --set image.tag=${IMAGE_TAG} \
                                    --set service.port=${port}
                            """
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
                echo '❌ Deployment Failed'
            }
        }
    }
}
