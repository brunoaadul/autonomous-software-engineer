"use strict";
const TOKEN_KEY="ase.accessToken";
const state={token:sessionStorage.getItem(TOKEN_KEY),account:null,selectedProjectId:null,gitReviewToken:null,gitReviewNumber:null,adminProviders:[],selectedAdminProvider:null};
let testRunPoll=null;
const $=(id)=>document.getElementById(id);
function setHidden(element,hidden){element.hidden=hidden}
function parseApiError(payload,status){
  if(payload&&typeof payload.message==="string"&&payload.message.trim())return payload.message;
  if(payload&&typeof payload.error==="string"&&payload.error.trim())return payload.error;
  if(status===401)return "Your session is no longer valid. Please sign in again.";
  if(status===402)return "Your 30-day free trial has ended. Add a payment method to continue.";
  if(status===429)return "Too many requests. Please try again shortly.";
  if(status>=500)return "The service is temporarily unavailable. Please try again.";
  return "The request could not be completed.";
}
async function api(path,options={}){
  const headers=new Headers(options.headers||{});
  if(options.body)headers.set("Content-Type","application/json");
  if(state.token)headers.set("Authorization",`Bearer ${state.token}`);
  let response;
  try{response=await fetch(path,{...options,headers})}
  catch(_error){throw{message:"Cannot reach the service. Check your connection and try again.",status:0}}
  let payload=null,text=await response.text();
  if(text){try{payload=JSON.parse(text)}catch(_error){payload=null}}
  if(!response.ok)throw{message:parseApiError(payload,response.status),status:response.status,payload};
  return payload;
}
async function checkHealth(){
  try{
    const payload=await api("/api/v1/health"),up=payload&&payload.status==="UP";
    $("healthTelemetry").textContent=up?"up":"degraded";$("healthValue").textContent=up?"UP":"Unknown";
    $("healthDot").classList.toggle("lime",up);$("healthDot").classList.toggle("error",!up);
    $("connectionStatus").lastElementChild.textContent=up?"API connected":"API degraded";
  }catch(_error){
    $("healthTelemetry").textContent="down";$("healthValue").textContent="DOWN";
    $("healthDot").classList.add("error");$("connectionStatus").lastElementChild.textContent="API unavailable";
  }
}
function setAuthMode(mode){
  const isRegister=mode==="register";
  $("loginTab").classList.toggle("active",!isRegister);$("registerTab").classList.toggle("active",isRegister);
  $("loginTab").setAttribute("aria-selected",String(!isRegister));$("registerTab").setAttribute("aria-selected",String(isRegister));
  $("authTitle").textContent=isRegister?"Create account":"Sign in";
  $("authSubmit").querySelector("span").textContent=isRegister?"Create account":"Sign in";
  $("password").autocomplete=isRegister?"new-password":"current-password";
  $("passwordHelp").textContent=isRegister?"Choose a password with 12 or more characters.":"Use 12 or more characters.";
  $("authForm").dataset.mode=mode;$("authError").hidden=true;
}
function showLoggedOut(){
  state.account=null;setHidden($("loadingState"),true);setHidden($("authSection"),false);
  setHidden($("setupSection"),true);setHidden($("workbenchSection"),true);setHidden($("billingNotice"),true);setHidden($("codebaseSection"),true);setHidden($("gitSection"),true);
  setHidden($("adminSection"),true);setHidden($("adminPanelButton"),true);setHidden($("backToWorkbenchButton"),true);
  setHidden($("signOutButton"),true);$("pageTitle").textContent="Start with a clear workspace.";
  $("greetingEyebrow").textContent="AUTONOMOUS ENGINEER";$("authTelemetry").textContent="signed out";
  $("paymentTelemetry").textContent="not checked";
  const billing=new URLSearchParams(location.search).get("billing");
  if(billing==="cancel"){$("authError").textContent="Card setup was canceled. No payment method was set up.";$("authError").hidden=false}
  if(billing==="success"){$("authError").textContent="Setup was returned to the workspace. Confirming a card can take a moment.";$("authError").hidden=false}
}
function showLoggedIn(account){
  state.account=account;setHidden($("loadingState"),true);setHidden($("authSection"),true);setHidden($("signOutButton"),false);
  setHidden($("adminPanelButton"),!account.admin);setHidden($("backToWorkbenchButton"),true);setHidden($("adminSection"),true);
  $("accountEmail").textContent=account.email||"Unavailable";$("authTelemetry").textContent="signed in";
  setHidden($("setupSection"),true);setHidden($("workbenchSection"),false);
  $("pageTitle").textContent="Welcome to the workbench.";$("greetingEyebrow").textContent="WORKSPACE / "+(account.email||"ACCOUNT");
  if(account.paymentMethodSaved){
    $("accountMethod").innerHTML='<span class="method-state">Saved</span>';$("paymentTelemetry").textContent="saved";
    $("readinessPayment").textContent="Saved";
    setHidden($("billingNotice"),true);
  }else{
    $("accountMethod").innerHTML='<span class="method-state">Not needed for trial</span>';$("paymentTelemetry").textContent="trial";
    $("readinessPayment").textContent="30-day free trial";
    setHidden($("billingNotice"),!account.trialActive);
    if(account.trialActive){
      const end=new Date(account.trialEndsAt);
      $("billingNoticeTitle").textContent=end.toString()=="Invalid Date"
        ?"Free for 30 days"
        :"Free trial ends "+end.toLocaleDateString();
      $("billingNoticeButton").textContent="Optional card setup";
    }else{
      $("billingNoticeTitle").textContent="Trial ended - card setup required";
      $("billingNoticeButton").textContent="Set up card";
    }
  }
  loadProjects();
}
function renderProjects(projects){
  const container=$("projectItems");
  container.replaceChildren();
  const projectSelect=$("taskProject");
  projectSelect.replaceChildren();
  if(projects.length===0){
    $("projectListStatus").textContent="No projects yet. Create one above to get started.";
    $("taskIntake").hidden=true;
    $("codebaseSection").hidden=true;
    $("gitSection").hidden=true;
    $("commandSection").hidden=true;
    $("testRunSection").hidden=true;
    $("taskItems").replaceChildren();
    $("taskListStatus").textContent="Create a project before submitting a request.";
    $("projectProgress").hidden=true;
    state.selectedProjectId=null;
    return;
  }
  $("taskIntake").hidden=false;
  $("codebaseSection").hidden=false;
  $("gitSection").hidden=false;
  const placeholder=document.createElement("option");
  placeholder.value="";
  placeholder.textContent="Choose a project";
  projectSelect.append(placeholder);
  for(const project of projects){
    const option=document.createElement("option");
    option.value=project.id;
    option.textContent=project.name;
    projectSelect.append(option);
  }
  const selectedProject=projects.some(project=>project.id===state.selectedProjectId)
    ?state.selectedProjectId:projects[0].id;
  state.selectedProjectId=selectedProject;
  projectSelect.value=selectedProject;
  $("projectListStatus").textContent=`${projects.length} project${projects.length===1?"":"s"} saved`;
  for(const project of projects){
    const article=document.createElement("article");
    article.className="project-item";
    const heading=document.createElement("div");
    heading.className="project-item-heading";
    const title=document.createElement("h4");
    title.textContent=project.name;
    const created=document.createElement("time");
    created.dateTime=project.createdAt;
    created.textContent=new Date(project.createdAt).toLocaleDateString();
    heading.append(title,created);
    const description=document.createElement("p");
    description.textContent=project.description;
    const objective=document.createElement("p");
    objective.className="project-objective";
    objective.textContent=`Objective: ${project.objective}`;
    article.append(heading,description,objective);
    container.append(article);
  }
  loadProjectTasks();
  loadCodebaseInspection();
  loadGitStatus();
}
function renderTasks(tasks){
  const container=$("taskItems");
  container.replaceChildren();
  const commandTask=$("commandTask");
  if(commandTask){
    commandTask.replaceChildren();
  }
  if(tasks.length===0){
    $("taskListStatus").textContent="No requests submitted for this project.";
    $("commandSection").hidden=true;
    $("testRunSection").hidden=true;
    return;
  }
  const completedCount=tasks.filter(task=>task.status==="COMPLETED").length;
  const activeCount=tasks.filter(task=>task.status==="IN_PROGRESS").length;
  $("taskListStatus").textContent=`${tasks.length} request${tasks.length===1?"":"s"} saved · ${completedCount} complete · ${activeCount} in progress`;
  const runnableTasks=tasks.filter(task=>task.status==="APPROVED"||task.status==="IN_PROGRESS");
  if(commandTask){
    for(const task of runnableTasks){
      const option=document.createElement("option");
      option.value=task.id;
      option.textContent=`${task.status} · ${task.description.slice(0,80)}`;
      commandTask.append(option);
    }
  }
  $("commandSection").hidden=runnableTasks.length===0;
  if(runnableTasks.length>0){
    loadCommandExecutions(runnableTasks[0].id);
    loadTestRuns(runnableTasks[0].id);
  }else{
    $("testRunSection").hidden=true;
  }
  for(const task of tasks){
    const article=document.createElement("article");
    article.className="project-item";
    const heading=document.createElement("div");
    heading.className="project-item-heading";
    const status=document.createElement("span");
    status.className="task-status";
    status.textContent=task.status;
    const created=document.createElement("time");
    created.dateTime=task.createdAt;
    created.textContent=new Date(task.createdAt).toLocaleString();
    heading.append(status,created);
    const description=document.createElement("p");
    description.className="task-description";
    description.textContent=task.description;
    article.append(heading,description);
    if(task.interpretation){
      const interpretation=document.createElement("p");
      interpretation.className="task-analysis";
      interpretation.textContent=`Interpretation: ${task.interpretation}`;
      article.append(interpretation);
    }
    for(const [labelText,values] of [
      ["Acceptance criteria",task.acceptanceCriteria],
      ["Assumptions",task.assumptions],
      ["Conflicts",task.conflicts]
    ]){
      if(!Array.isArray(values)||values.length===0)continue;
      const section=document.createElement("div");
      section.className="task-analysis";
      const label=document.createElement("strong");
      label.textContent=labelText;
      const list=document.createElement("ul");
      for(const value of values){
        const item=document.createElement("li");
        item.textContent=value;
        list.append(item);
      }
      section.append(label,list);
      article.append(section);
    }
    if(Array.isArray(task.clarifications)&&task.clarifications.length){
      const clarification=document.createElement("div");
      clarification.className="task-analysis";
      const label=document.createElement("strong");
      label.textContent="Questions to clarify";
      const list=document.createElement("ul");
      const answers=Array.isArray(task.clarificationAnswers)?task.clarificationAnswers:[];
      task.clarifications.forEach((question,index)=>{
        const item=document.createElement("li");
        item.textContent=question;
        if(answers[index]&&task.status!=="SUBMITTED"){
          const answer=document.createElement("p");
          answer.className="clarification-answer";
          answer.textContent=`Answer: ${answers[index]}`;
          item.append(answer);
        }
        list.append(item);
      });
      clarification.append(label,list);
      article.append(clarification);
      if(task.status==="SUBMITTED"){
        const form=document.createElement("form");
        form.className="clarification-form";
        form.dataset.taskId=task.id;
        task.clarifications.forEach((question,index)=>{
          const field=document.createElement("div");
          field.className="field";
          const fieldLabel=document.createElement("label");
          fieldLabel.textContent=question;
          const textarea=document.createElement("textarea");
          textarea.name="answer";
          textarea.rows=2;
          textarea.maxLength=2000;
          textarea.required=true;
          textarea.value=answers[index]||"";
          fieldLabel.append(textarea);
          field.append(fieldLabel);
          form.append(field);
        });
        const submit=document.createElement("button");
        submit.type="submit";
        submit.className="task-review-button secondary";
        submit.textContent=answers.length?"Update answers":"Save answers";
        form.append(submit);
        article.append(form);
      }
    }
    if(Array.isArray(task.implementationTasks)&&task.implementationTasks.length){
      const plan=document.createElement("div");
      plan.className="task-analysis";
      const label=document.createElement("strong");
      label.textContent="Proposed implementation tasks";
      const list=document.createElement("ol");
      for(const implementationTask of task.implementationTasks){
        const item=document.createElement("li");
        item.className="implementation-task";
        const description=document.createElement("span");
        description.textContent=implementationTask.description;
        const metadata=document.createElement("span");
        metadata.className="implementation-task-meta";
        const dependencies=implementationTask.dependsOn.length
          ?implementationTask.dependsOn.map(id=>`Task ${id}`).join(", ")
          :"None";
        metadata.textContent=`Priority: ${implementationTask.priority} · Depends on: ${dependencies}`;
        item.append(description,metadata);
        list.append(item);
      }
      plan.append(label,list);
      article.append(plan);
    }else if(Array.isArray(task.implementationPlan)&&task.implementationPlan.length){
      const plan=document.createElement("div");
      plan.className="task-analysis";
      const label=document.createElement("strong");
      label.textContent="Proposed implementation plan";
      const list=document.createElement("ol");
      for(const step of task.implementationPlan){
        const item=document.createElement("li");item.textContent=step;list.append(item);
      }
      plan.append(label,list);
      article.append(plan);
    }
      if(task.status==="SUBMITTED"){
        const review=document.createElement("div");
        review.className="task-review";
        const approve=document.createElement("button");
        approve.type="button";approve.className="task-review-button";approve.dataset.review="APPROVE";approve.dataset.taskId=task.id;approve.textContent="Approve plan";
        approve.disabled=Array.isArray(task.clarifications)&&task.clarifications.length>0
          &&(!Array.isArray(task.clarificationAnswers)||task.clarificationAnswers.length!==task.clarifications.length);
        const reject=document.createElement("button");
        reject.type="button";reject.className="task-review-button secondary";reject.dataset.review="REJECT";reject.dataset.taskId=task.id;reject.textContent="Reject plan";
        review.append(approve,reject);article.append(review);
      }else if(task.reviewReason){
        const reviewResult=document.createElement("p");
        reviewResult.className="task-analysis";
        reviewResult.textContent=`Review reason: ${task.reviewReason}`;
        article.append(reviewResult);
      }
    const statusActions={
      APPROVED:[["START","Mark in progress"]],
      IN_PROGRESS:[["COMPLETE","Mark complete"],["BLOCK","Mark blocked"]],
      BLOCKED:[["RESUME","Resume work"]]
    }[task.status]||[];
    if(statusActions.length){
      const actions=document.createElement("div");
      actions.className="task-review";
      for(const [action,label] of statusActions){
        const button=document.createElement("button");
        button.type="button";
        button.className="task-review-button"+(action==="BLOCK"?" secondary":"");
        button.dataset.taskAction=action;
        button.dataset.taskId=task.id;
        button.textContent=label;
        actions.append(button);
      }
      article.append(actions);
    }
    const history=document.createElement("details");
    history.className="task-analysis task-history";
    history.dataset.taskId=task.id;
    const historySummary=document.createElement("summary");
    historySummary.textContent="Activity history";
    history.append(historySummary);
    article.append(history);
    container.append(article);
  }
}
async function loadCommandExecutions(taskId){
  if(!state.selectedProjectId||!taskId)return;
  $("commandListStatus").textContent="Loading command history…";
  try{
    const executions=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/commands`);
    const container=$("commandItems");
    container.replaceChildren();
    if(!Array.isArray(executions)||executions.length===0){
      $("commandListStatus").textContent="No commands executed for this task.";
      return;
    }
    $("commandListStatus").textContent=`${executions.length} command execution${executions.length===1?"":"s"}`;
    for(const execution of executions){
      const article=document.createElement("article");
      article.className="project-item";
      const heading=document.createElement("div");
      heading.className="project-item-heading";
      const status=document.createElement("span");
      status.className="task-status";
      status.textContent=execution.status;
      const command=document.createElement("time");
      command.textContent=`${execution.executable} ${(execution.arguments||[]).join(" ")}`;
      heading.append(status,command);
      const output=document.createElement("pre");
      output.textContent=(execution.stdout||execution.stderr||"No output yet.");
      output.style.whiteSpace="pre-wrap";
      article.append(heading,output);
      if(execution.status==="RUNNING"){
        const button=document.createElement("button");
        button.type="button";
        button.className="text-button";
        button.textContent="Cancel";
        button.dataset.executionId=execution.id;
        article.append(button);
      }
      container.append(article);
    }
  }catch(error){
    $("commandListStatus").textContent=error.message||"Command history could not be loaded.";
  }
}
async function loadTestRuns(taskId){
  if(!state.selectedProjectId||!taskId)return;
  if(testRunPoll){clearTimeout(testRunPoll);testRunPoll=null}
  $("testRunSection").hidden=false;
  $("testRunListStatus").textContent="Loading test history…";
  try{
    const runs=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/test-runs`);
    const container=$("testRunItems");
    container.replaceChildren();
    if(!Array.isArray(runs)||runs.length===0){
      $("testRunListStatus").textContent="No test runs for this task.";
      return;
    }
    const running=runs.some(run=>run.status==="QUEUED"||run.status==="RUNNING");
    let repairsRunning=false;
    $("testRunListStatus").textContent=`${runs.length} test run${runs.length===1?"":"s"} recorded`;
    for(const run of runs){
      const article=document.createElement("article");
      article.className="project-item";
      const heading=document.createElement("div");
      heading.className="project-item-heading";
      const status=document.createElement("span");
      status.className="task-status";
      status.textContent=run.status;
      const framework=document.createElement("time");
      framework.textContent=`${run.framework} · exit ${run.exitCode??"pending"}`;
      heading.append(status,framework);
      article.append(heading);
      if(run.testCount!==null&&run.testCount!==undefined){
        const summary=document.createElement("p");
        summary.textContent=`${run.testCount} tests · ${run.failureCount} failures · ${run.errorCount} errors · ${run.skippedCount} skipped`;
        article.append(summary);
      }
      const output=document.createElement("pre");
      output.textContent=run.output||"Waiting for test output…";
      output.style.whiteSpace="pre-wrap";
      article.append(output);
      let repairs=[];
      let repairHistoryLoaded=true;
      try{
        const repairHistory=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/test-runs/${encodeURIComponent(run.id)}/repairs`);
        if(!Array.isArray(repairHistory))throw{message:"The service returned invalid repair history."};
        repairs=repairHistory;
      }catch(error){
        repairHistoryLoaded=false;
        const repairError=document.createElement("p");
        repairError.className="form-error";
        repairError.textContent=error.message||"Repair history could not be loaded.";
        article.append(repairError);
      }
      if(Array.isArray(repairs)){
        for(const repair of repairs){
          const repairStatus=document.createElement("p");
          repairStatus.className="task-status";
          repairStatus.textContent=`Repair attempt: ${repair.status}`;
          article.append(repairStatus);
          if(repair.diagnosis){
            const diagnosis=document.createElement("p");
            diagnosis.textContent=repair.diagnosis;
            article.append(diagnosis);
          }
          if(repair.fixSummary){
            const summary=document.createElement("p");
            summary.textContent=`Proposed fix: ${repair.fixSummary}`;
            article.append(summary);
          }
          if(Array.isArray(repair.changedFiles)&&repair.changedFiles.length){
            const changed=document.createElement("p");
            changed.textContent=`Files changed: ${repair.changedFiles.join(", ")}`;
            article.append(changed);
          }
          if(repair.verificationOutput){
            const verification=document.createElement("pre");
            verification.textContent=repair.verificationOutput;
            verification.style.whiteSpace="pre-wrap";
            article.append(verification);
          }
          if(["QUEUED","ANALYZING","VERIFYING","APPLYING"].includes(repair.status)){
            repairsRunning=true;
          }
        }
      }
      if(repairHistoryLoaded&&(run.status==="FAILED"||run.status==="ERROR")
          &&!repairs.some(repair=>["QUEUED","ANALYZING","VERIFYING","APPLYING","APPLIED"].includes(repair.status))){
        const repairButton=document.createElement("button");
        repairButton.type="button";
        repairButton.className="text-button";
        repairButton.textContent="Diagnose and try a verified repair";
        repairButton.dataset.testRepairRunId=run.id;
        article.append(repairButton);
      }
      if(run.status==="QUEUED"||run.status==="RUNNING"){
        const button=document.createElement("button");
        button.type="button";
        button.className="text-button";
        button.textContent="Cancel run";
        button.dataset.testRunId=run.id;
        article.append(button);
      }
      container.append(article);
    }
    if(running||repairsRunning)testRunPoll=setTimeout(()=>loadTestRuns(taskId),1500);
  }catch(error){
    $("testRunListStatus").textContent=error.message||"Test history could not be loaded.";
  }
}
async function loadProjectTasks(){
  const projectId=state.selectedProjectId;
  if(!projectId){$("projectProgress").hidden=true;return}
  $("taskListStatus").textContent="Loading requests…";
  try{
    const tasks=await api(`/api/v1/projects/${encodeURIComponent(projectId)}/tasks`);
    if(projectId===state.selectedProjectId)renderTasks(Array.isArray(tasks)?tasks:[]);
  }catch(error){
    if(projectId===state.selectedProjectId){
      $("taskListStatus").textContent=error.message||"Requests could not be loaded.";
    }
  }
  await loadProjectProgress(projectId);
}
async function loadProjectProgress(projectId){
  if(projectId!==state.selectedProjectId)return;
  const section=$("projectProgress");
  section.hidden=false;
  $("projectProgressSummary").textContent="Loading project progress…";
  try{
    const progress=await api(`/api/v1/projects/${encodeURIComponent(projectId)}/progress`);
    if(projectId!==state.selectedProjectId)return;
    if(!progress||!Number.isInteger(progress.completionPercent)
        ||progress.completionPercent<0||progress.completionPercent>100){
      throw{message:"The service returned invalid project progress data."};
    }
    $("projectProgressPercent").textContent=`${progress.completionPercent}%`;
    $("projectProgressBar").value=progress.completionPercent;
    $("projectProgressSummary").textContent=`${progress.completedTasks} of ${progress.totalTasks} requests completed.`;
    $("projectProgressBreakdown").textContent=
      `Submitted ${progress.submittedTasks} · Approved ${progress.approvedTasks} · In progress ${progress.inProgressTasks} · Blocked ${progress.blockedTasks} · Rejected ${progress.rejectedTasks}`;
  }catch(error){
    if(projectId===state.selectedProjectId){
      $("projectProgressSummary").textContent=error.message||"Project progress could not be loaded.";
      $("projectProgressBreakdown").textContent="";
    }
  }
}
async function loadCodebaseInspection(){
  const projectId=state.selectedProjectId;
  if(!projectId)return;
  $("codebaseResult").hidden=true;
  try{
    const inspection=await api(`/api/v1/projects/${encodeURIComponent(projectId)}/codebase`);
    if(projectId!==state.selectedProjectId)return;
    if(!inspection||!inspection.repositoryUrl)return;
    $("codebaseResult").hidden=false;
    $("codebaseRepository").textContent=inspection.repositoryUrl;
    $("codebaseRevision").textContent=inspection.repositoryRevision||"unknown";
    $("codebaseSummary").textContent=inspection.summary||"No summary available.";
    $("codebaseInspectedAt").textContent=inspection.inspectedAt
      ?`Inspected ${new Date(inspection.inspectedAt).toLocaleString()}`
      :"";
  }catch(error){
    if(projectId===state.selectedProjectId){
      $("codebaseError").textContent=error.message||"Codebase inspection could not be loaded.";
      $("codebaseError").hidden=false;
    }
  }
}
function setGitRepositoryControls(initialized){
  $("gitInitialize").hidden=initialized;
  for(const id of ["gitShowDiff","gitShowStagedDiff","gitPush","gitPull","gitBranchForm",
    "gitCommitForm","gitRestoreForm","gitConflictForm","gitPullRequestForm",
    "gitLoadHistory","gitLoadPullRequests","gitReviewPullRequest","gitMergeMethod","gitMergePullRequest"]){
    $(id).hidden=!initialized;
  }
}
async function loadGitStatus(){
  const projectId=state.selectedProjectId;
  if(!projectId)return;
  $("gitStatus").textContent="Checking repository status…";
  try{
    const status=await api(`/api/v1/projects/${encodeURIComponent(projectId)}/version-control/status`);
    if(projectId!==state.selectedProjectId)return;
    state.gitStatus=status;
    setGitRepositoryControls(Boolean(status&&status.initialized));
    if(!status||!status.initialized){
      $("gitStatus").textContent="No Git repository is initialized for this project.";
      $("gitCommitPaths").value="";$("gitRestorePaths").value="";
      $("gitConflictForm").hidden=true;
      return;
    }
    const changed=[...(status.stagedFiles||[]),...(status.modifiedFiles||[]),...(status.untrackedFiles||[])];
    const remoteSummary=status.remotes&&status.remotes.length?` · Remotes: ${status.remotes.join(", ")}`:" · No remote configured";
    $("gitStatus").textContent=`Branch ${status.branch||"unknown"} · ${status.stagedFiles.length} staged · ${status.modifiedFiles.length} modified · ${status.untrackedFiles.length} untracked · ${status.ahead} ahead / ${status.behind} behind${remoteSummary}`;
    $("gitCommitPaths").value=[...new Set(changed)].join("\n");
    $("gitRestorePaths").value=[...new Set([...(status.stagedFiles||[]),...(status.modifiedFiles||[])])].join("\n");
    $("gitConflictForm").hidden=!Array.isArray(status.conflictedFiles)||status.conflictedFiles.length===0;
    if(status.conflictedFiles&&status.conflictedFiles.length){
      $("gitStatus").textContent+=` · Conflicts: ${status.conflictedFiles.join(", ")}`;
      if(status.conflictedFiles.length===1)$("gitConflictPath").value=status.conflictedFiles[0];
    }
  }catch(error){
    if(projectId===state.selectedProjectId){
      $("gitStatus").textContent=error.message||"Repository status could not be loaded.";
      setGitRepositoryControls(false);
    }
  }
}
async function performGitOperation(path,body=null,method="POST"){
  $("gitError").hidden=true;$("gitOutput").hidden=true;
  try{
    const result=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/version-control${path}`,{
      method,
      ...(body===null?{}:{body:JSON.stringify(body)})
    });
    $("gitOperationStatus").textContent=result&&result.message?result.message:"Git operation completed.";
    if(result&&result.status)await loadGitStatus();
    return result;
  }catch(error){
    $("gitError").textContent=error.message||"Git operation could not be completed.";
    $("gitError").hidden=false;
    return null;
  }
}
async function showGitDiff(staged){
  const result=await performGitOperation(`/diff?staged=${staged}` ,null,"GET");
  if(!result)return;
  $("gitOutput").textContent=result.diff||"No diff.";
  if(result.truncated)$("gitOutput").textContent+="\n[Diff truncated for display.]";
  $("gitOutput").hidden=false;
}
async function loadGitPullRequests(){
  $("gitError").hidden=true;
  try{
    const requests=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/version-control/pull-requests?state=open`);
    const container=$("gitPullRequestItems");container.replaceChildren();
    if(!Array.isArray(requests)||requests.length===0){
      $("gitOperationStatus").textContent="No open pull requests were found.";
      return;
    }
    for(const request of requests){
      const article=document.createElement("article");article.className="project-item";
      const heading=document.createElement("div");heading.className="project-item-heading";
      const title=document.createElement("h4");title.textContent=`#${request.number} ${request.title}`;
      const stateLabel=document.createElement("span");stateLabel.className="task-status";stateLabel.textContent=request.state;
      heading.append(title,stateLabel);
      const branches=document.createElement("p");branches.textContent=`${request.headBranch} → ${request.baseBranch}`;
      article.append(heading,branches);
      if(typeof request.url==="string"&&request.url.startsWith("https://")){
        const link=document.createElement("a");link.href=request.url;link.rel="noopener noreferrer";link.target="_blank";link.textContent="Open pull request";
        article.append(link);
      }
      container.append(article);
    }
    $("gitOperationStatus").textContent=`${requests.length} open pull request${requests.length===1?"":"s"}.`;
  }catch(error){
    $("gitError").textContent=error.message||"Pull requests could not be loaded.";
    $("gitError").hidden=false;
  }
}
async function loadGitHistory(){
  $("gitError").hidden=true;
  try{
    const commits=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/version-control/history`);
    const container=$("gitHistoryItems");container.replaceChildren();
    for(const commit of commits||[]){
      const article=document.createElement("article");article.className="project-item";
      const heading=document.createElement("div");heading.className="project-item-heading";
      const subject=document.createElement("h4");subject.textContent=commit.subject;
      const hash=document.createElement("code");hash.textContent=commit.hash.slice(0,12);
      heading.append(subject,hash);
      const details=document.createElement("p");details.textContent=`${commit.author} · ${new Date(commit.committedAt).toLocaleString()}`;
      article.append(heading,details);container.append(article);
    }
    if(!commits||commits.length===0)$("gitOperationStatus").textContent="No commits yet.";
  }catch(error){
    $("gitError").textContent=error.message||"Commit history could not be loaded.";
    $("gitError").hidden=false;
  }
}
async function loadProjects(){
  const status=$("projectListStatus");
  status.textContent="Loading projects…";
  try{
    const projects=await api("/api/v1/projects");
    renderProjects(Array.isArray(projects)?projects:[]);
  }catch(error){
    status.textContent=error.message||"Projects could not be loaded.";
  }
}
function providerDefaults(provider){
  const defaults={
    OPENAI:{baseUrl:"https://api.openai.com/v1",model:"gpt-4o-mini"},
    ANTHROPIC:{baseUrl:"https://api.anthropic.com/v1",model:"claude-3-5-sonnet-latest"},
    GOOGLE:{baseUrl:"https://generativelanguage.googleapis.com/v1beta",model:"gemini-2.0-flash"},
    AZURE_OPENAI:{baseUrl:"",model:"",apiVersion:"2024-10-21"},
    OPENAI_COMPATIBLE:{baseUrl:"",model:""},
    OLLAMA:{baseUrl:"http://localhost:11434",model:"qwen2.5-coder:7b"}
  };
  return defaults[provider]||{baseUrl:"",model:""};
}
function selectAdminProvider(provider){
  state.selectedAdminProvider=provider;
  for(const button of $("adminProviderItems").querySelectorAll(".admin-provider-item")){
    button.setAttribute("aria-pressed",String(button.dataset.provider===provider));
  }
  const configured=state.adminProviders.find(item=>item.provider===provider);
  const defaults=providerDefaults(provider);
  $("adminProvider").value=provider;
  $("adminProviderBaseUrl").value=configured?.baseUrl||defaults.baseUrl;
  $("adminProviderModel").value=configured?.model||defaults.model;
  $("adminProviderApiVersion").value=configured?.apiVersion||defaults.apiVersion||"";
  $("adminProviderKey").value="";
  $("adminProviderEnabled").checked=Boolean(configured?.enabled);
  $("adminProviderActive").checked=Boolean(configured?.active);
  $("adminProviderClearKey").checked=false;
  $("adminApiKeyField").hidden=provider==="OLLAMA";
  $("adminApiVersionField").hidden=provider!=="AZURE_OPENAI";
  $("adminProviderTest").disabled=!configured?.enabled;
}
function renderAdminProviders(providers){
  state.adminProviders=providers;
  const container=$("adminProviderItems");
  container.replaceChildren();
  for(const provider of providers){
    const button=document.createElement("button");
    button.type="button";button.className="admin-provider-item";
    button.dataset.provider=provider.provider;
    button.setAttribute("aria-pressed",String(provider.provider===state.selectedAdminProvider));
    const name=document.createElement("strong");name.textContent=provider.displayName;
    const status=document.createElement("span");
    status.textContent=provider.active?"Active":provider.enabled?"Enabled":"Not configured";
    const credential=document.createElement("small");
    credential.textContent=provider.provider==="OLLAMA"?"Local endpoint":provider.credentialConfigured?"API key saved":"No API key";
    button.append(name,status,credential);
    button.addEventListener("click",()=>selectAdminProvider(provider.provider));
    container.append(button);
  }
  const selected=state.selectedAdminProvider||providers.find(provider=>provider.active)?.provider||"OPENAI";
  selectAdminProvider(selected);
}
function renderAdminUsers(users){
  const rows=$("adminUserRows");rows.replaceChildren();
  for(const user of users){
    const row=document.createElement("tr");
    const email=document.createElement("td");email.textContent=user.email;
    const status=document.createElement("td");status.textContent=user.enabled?"Enabled":"Disabled";
    const role=document.createElement("td");role.textContent=user.admin?"Admin":"User";
    const created=document.createElement("td");created.textContent=new Date(user.createdAt).toLocaleDateString();
    const actionCell=document.createElement("td");
    const button=document.createElement("button");button.type="button";button.className="admin-row-action";
    button.textContent=user.enabled?"Disable":"Enable";
    button.disabled=user.admin;
    button.title=user.admin?"Allowlisted admin accounts cannot be disabled here.":"Change account access";
    button.addEventListener("click",()=>updateAdminUser(user));
    actionCell.append(button);row.append(email,status,role,created,actionCell);rows.append(row);
  }
  if(users.length===0)rows.innerHTML='<tr><td colspan="5">No accounts found.</td></tr>';
}
function renderAdminProjects(projects){
  const rows=$("adminProjectRows");rows.replaceChildren();
  for(const project of projects){
    const row=document.createElement("tr");
    const name=document.createElement("td");name.textContent=project.name;
    const owner=document.createElement("td");owner.textContent=project.ownerEmail;
    const repository=document.createElement("td");repository.textContent=project.repositoryUrl||"Not connected";
    const created=document.createElement("td");created.textContent=new Date(project.createdAt).toLocaleDateString();
    row.append(name,owner,repository,created);rows.append(row);
  }
  if(projects.length===0)rows.innerHTML='<tr><td colspan="4">No projects found.</td></tr>';
}
async function loadAdminPanel(){
  const error=$("adminError");error.hidden=true;
  try{
    const [overview,providers,users,projects]=await Promise.all([
      api("/api/v1/admin/overview"),api("/api/v1/admin/providers"),
      api("/api/v1/admin/users"),api("/api/v1/admin/projects")
    ]);
    $("adminAccountCount").textContent=overview.totalAccounts;
    $("adminEnabledAccountCount").textContent=overview.enabledAccounts;
    $("adminProjectCount").textContent=overview.totalProjects;
    $("adminActiveProvider").textContent=overview.activeProvider==="NOT_CONFIGURED"?"Not configured":overview.activeProvider;
    $("adminEncryptionStatus").textContent=overview.encryptionConfigured?"Credential encryption ready":"Set server encryption key";
    $("adminEncryptionStatus").classList.toggle("admin-ready",overview.encryptionConfigured);
    renderAdminProviders(providers);renderAdminUsers(users);renderAdminProjects(projects);
  }catch(requestError){
    error.textContent=requestError.message||"The admin dashboard could not be loaded.";
    error.hidden=false;
  }
}
function openAdminPanel(){
  if(!state.account?.admin)return;
  setHidden($("workbenchSection"),true);setHidden($("adminSection"),false);
  setHidden($("adminPanelButton"),true);setHidden($("backToWorkbenchButton"),false);
  $("pageTitle").textContent="Application control";$("greetingEyebrow").textContent="ADMIN / "+state.account.email;
  loadAdminPanel();
}
function openWorkbench(){
  setHidden($("adminSection"),true);setHidden($("workbenchSection"),false);
  setHidden($("adminPanelButton"),!state.account?.admin);setHidden($("backToWorkbenchButton"),true);
  $("pageTitle").textContent="Welcome to the workbench.";
  $("greetingEyebrow").textContent="WORKSPACE / "+(state.account?.email||"ACCOUNT");
}
async function updateAdminUser(user){
  const error=$("adminError");error.hidden=true;
  try{
    await api(`/api/v1/admin/users/${encodeURIComponent(user.accountId)}`,{
      method:"PUT",body:JSON.stringify({enabled:!user.enabled})
    });
    await loadAdminPanel();
  }catch(requestError){error.textContent=requestError.message||"Account access could not be changed.";error.hidden=false}
}
async function restoreSession(){
  setHidden($("loadingState"),false);
  if(!state.token){showLoggedOut();return}
  try{showLoggedIn(await api("/api/v1/auth/me"))}
  catch(error){
    if(error.status===401){sessionStorage.removeItem(TOKEN_KEY);state.token=null}
    showLoggedOut();
  }
}
$("loginTab").addEventListener("click",()=>setAuthMode("login"));
$("registerTab").addEventListener("click",()=>setAuthMode("register"));
$("authForm").addEventListener("submit",async(event)=>{
  event.preventDefault();
  const mode=$("authForm").dataset.mode||"login",email=$("email").value.trim(),password=$("password").value,errorElement=$("authError");
  errorElement.hidden=true;
  if(!email||!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)){errorElement.textContent="Enter a valid email address.";errorElement.hidden=false;$("email").focus();return}
  if(password.length<12){errorElement.textContent="Password must be at least 12 characters.";errorElement.hidden=false;$("password").focus();return}
  const submit=$("authSubmit");submit.disabled=true;submit.querySelector("span").textContent=mode==="register"?"Creating account…":"Signing in…";
  try{
    const auth=await api(`/api/v1/auth/${mode}`,{method:"POST",body:JSON.stringify({email,password})});
    state.token=auth.accessToken;sessionStorage.setItem(TOKEN_KEY,auth.accessToken);$("authForm").reset();await restoreSession();
  }catch(error){errorElement.textContent=error.message||"The account request could not be completed.";errorElement.hidden=false}
  finally{
    submit.disabled=false;
    submit.querySelector("span").textContent=mode==="register"?"Create account":"Sign in";
  }
});
async function startCardSetup(){
  const button=$("setupButton"),noticeButton=$("billingNoticeButton"),errorElement=$("billingError");
  errorElement.hidden=true;button.disabled=true;noticeButton.disabled=true;button.querySelector("span").textContent="Opening Stripe…";
  try{
    const payload=await api("/api/v1/billing/setup-session",{method:"POST"});
    if(!payload||typeof payload.checkoutUrl!=="string"||!payload.checkoutUrl.startsWith("https://"))throw{message:"Stripe did not return a valid setup URL. Please retry."};
    window.location.assign(payload.checkoutUrl);
  }catch(error){
    errorElement.textContent=error.message||"Payment setup could not be started.";errorElement.hidden=false;
    button.disabled=false;noticeButton.disabled=false;button.querySelector("span").textContent="Set up card with Stripe";
  }
}
$("setupButton").addEventListener("click",startCardSetup);$("billingNoticeButton").addEventListener("click",startCardSetup);
$("adminPanelButton").addEventListener("click",openAdminPanel);
$("backToWorkbenchButton").addEventListener("click",openWorkbench);
$("adminProvider").addEventListener("change",event=>selectAdminProvider(event.currentTarget.value));
$("adminProviderClearKey").addEventListener("change",event=>{
  if(event.currentTarget.checked)$("adminProviderKey").value="";
});
$("adminProviderKey").addEventListener("input",event=>{
  if(event.currentTarget.value)$("adminProviderClearKey").checked=false;
});
$("adminProviderForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const form=event.currentTarget,button=$("adminProviderSave"),error=$("adminError"),status=$("adminProviderStatus");
  error.hidden=true;status.textContent="";
  if(!form.reportValidity())return;
  const provider=$("adminProvider").value;
  button.disabled=true;button.textContent="Saving…";
  try{
    await api(`/api/v1/admin/providers/${encodeURIComponent(provider)}`,{
      method:"PUT",
      body:JSON.stringify({
        baseUrl:$("adminProviderBaseUrl").value.trim(),
        model:$("adminProviderModel").value.trim(),
        apiVersion:$("adminProviderApiVersion").value.trim(),
        apiKey:$("adminProviderKey").value,
        enabled:$("adminProviderEnabled").checked,
        active:$("adminProviderActive").checked,
        clearApiKey:$("adminProviderClearKey").checked
      })
    });
    status.textContent="Provider settings saved. The key is encrypted and will not be shown again.";
    await loadAdminPanel();
  }catch(requestError){error.textContent=requestError.message||"Provider settings could not be saved.";error.hidden=false}
  finally{button.disabled=false;button.textContent="Save provider"}
});
$("adminProviderTest").addEventListener("click",async()=>{
  const error=$("adminError"),status=$("adminProviderStatus"),button=$("adminProviderTest");
  error.hidden=true;status.textContent="Testing provider…";button.disabled=true;
  try{
    const result=await api(`/api/v1/admin/providers/${encodeURIComponent($("adminProvider").value)}/test`,{method:"POST"});
    status.textContent=result.message||"Provider test succeeded.";
  }catch(requestError){status.textContent="";error.textContent=requestError.message||"Provider test failed.";error.hidden=false}
  finally{button.disabled=false}
});
$("projectForm").addEventListener("submit",async(event)=>{
  event.preventDefault();
  const form=event.currentTarget,button=$("projectSubmit"),error=$("projectError");
  error.hidden=true;
  if(!form.reportValidity())return;
  const values=new FormData(form);
  button.disabled=true;button.querySelector("span").textContent="Creating…";
  try{
    await api("/api/v1/projects",{
      method:"POST",
      body:JSON.stringify({
        name:values.get("name"),
        description:values.get("description"),
        objective:values.get("objective")
      })
    });
    form.reset();
    await loadProjects();
  }catch(requestError){
    error.textContent=requestError.message||"Project could not be created.";
    error.hidden=false;
  }finally{
    button.disabled=false;button.querySelector("span").textContent="Create project";
  }
});
$("refreshProjects").addEventListener("click",loadProjects);
$("taskProject").addEventListener("change",event=>{
  state.selectedProjectId=event.currentTarget.value||null;
  loadProjectTasks();
  loadCodebaseInspection();
  state.gitReviewToken=null;state.gitReviewNumber=null;$("gitMergePullRequest").disabled=true;
  loadGitStatus();
});
$("taskItems").addEventListener("click",async event=>{
  const button=event.target.closest("[data-review]");
  if(!button)return;
  const decision=button.dataset.review;
  let reason=null;
  if(decision==="REJECT"){
    reason=window.prompt("Explain why this plan should be rejected:");
    if(reason===null)return;
  }
  button.disabled=true;
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(button.dataset.taskId)}/review`,{
      method:"PUT",
      body:JSON.stringify({decision,reason})
    });
    await loadProjectTasks();
  }catch(error){
    $("taskError").textContent=error.message||"The task review could not be saved.";
    $("taskError").hidden=false;
    button.disabled=false;
  }
});
$("taskItems").addEventListener("click",async event=>{
  const button=event.target.closest("[data-task-action]");
  if(!button)return;
  const action=button.dataset.taskAction;
  let reason=null;
  if(action==="BLOCK"){
    reason=window.prompt("Why is this task blocked?");
    if(reason===null)return;
    if(!reason.trim()){
      $("taskError").textContent="Enter a reason to mark this task as blocked.";
      $("taskError").hidden=false;
      return;
    }
  }
  button.disabled=true;
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(button.dataset.taskId)}/status`,{
      method:"PUT",
      body:JSON.stringify({action,reason})
    });
    $("taskError").hidden=true;
    await loadProjectTasks();
  }catch(error){
    $("taskError").textContent=error.message||"Task status could not be updated.";
    $("taskError").hidden=false;
    button.disabled=false;
  }
});
$("taskItems").addEventListener("toggle",async event=>{
  const details=event.target;
  if(!details.matches("details.task-history")||!details.open||details.dataset.loaded==="true")return;
  details.dataset.loaded="true";
  const list=document.createElement("ol");
  const loading=document.createElement("p");
  loading.textContent="Loading activity…";
  details.append(loading,list);
  try{
    const history=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(details.dataset.taskId)}/history`);
    loading.remove();
    if(!Array.isArray(history)||history.length===0){
      loading.textContent="No activity recorded yet.";
      details.append(loading);
      return;
    }
    for(const entry of history){
      const item=document.createElement("li");
      const transition=entry.fromStatus
        ?`${entry.fromStatus} → ${entry.toStatus}`
        :entry.toStatus;
      item.textContent=`${new Date(entry.createdAt).toLocaleString()}: ${transition}${entry.reason?` — ${entry.reason}`:""}`;
      list.append(item);
    }
  }catch(error){
    details.dataset.loaded="false";
    loading.textContent=error.message||"Activity history could not be loaded.";
    list.remove();
    details.append(loading);
  }
},true);
$("taskItems").addEventListener("submit",async event=>{
  const form=event.target.closest(".clarification-form");
  if(!form)return;
  event.preventDefault();
  if(!form.reportValidity())return;
  const button=form.querySelector('button[type="submit"]');
  const answers=Array.from(form.querySelectorAll('textarea[name="answer"]'),field=>field.value);
  button.disabled=true;
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(form.dataset.taskId)}/clarifications`,{
      method:"PUT",
      body:JSON.stringify({answers})
    });
    $("taskError").hidden=true;
    await loadProjectTasks();
  }catch(error){
    $("taskError").textContent=error.message||"Clarification answers could not be saved.";
    $("taskError").hidden=false;
    button.disabled=false;
  }
});
$("taskForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const form=event.currentTarget,button=$("taskSubmit"),error=$("taskError");
  error.hidden=true;
  if(!form.reportValidity())return;
  if(!state.selectedProjectId){
    error.textContent="Choose a project before saving a request.";
    error.hidden=false;
    return;
  }
  const values=new FormData(form);
  button.disabled=true;button.querySelector("span").textContent="Saving…";
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks`,{
      method:"POST",
      body:JSON.stringify({description:values.get("description")})
    });
    form.reset();
    await loadProjectTasks();
  }catch(requestError){
    error.textContent=requestError.message||"Request could not be saved.";
    error.hidden=false;
  }finally{
    button.disabled=false;button.querySelector("span").textContent="Save request";
  }
});
$("commandTask").addEventListener("change",event=>{
  loadCommandExecutions(event.currentTarget.value);
  loadTestRuns(event.currentTarget.value);
});
$("testRunForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const form=event.currentTarget,button=$("testRunSubmit"),error=$("testRunError");
  error.hidden=true;
  if(!form.reportValidity())return;
  const taskId=$("commandTask").value;
  if(!taskId||!state.selectedProjectId){
    error.textContent="Choose an approved or active task.";
    error.hidden=false;
    return;
  }
  button.disabled=true;button.querySelector("span").textContent="Starting tests…";
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/test-runs`,{
      method:"POST",
      body:JSON.stringify({
        framework:$("testFramework").value,
        workingDirectory:$("testWorkingDirectory").value,
        timeoutSeconds:Number($("testTimeout").value)
      })
    });
    await loadTestRuns(taskId);
  }catch(requestError){
    error.textContent=requestError.message||"Tests could not be started.";
    error.hidden=false;
  }finally{
    button.disabled=false;button.querySelector("span").textContent="Run tests";
  }
});
$("testRunItems").addEventListener("click",async event=>{
  const taskId=$("commandTask").value;
  const repairButton=event.target.closest("button[data-test-repair-run-id]");
  if(repairButton){
    repairButton.disabled=true;
    try{
      await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/test-runs/${encodeURIComponent(repairButton.dataset.testRepairRunId)}/repairs`,{
        method:"POST"
      });
      await loadTestRuns(taskId);
    }catch(error){
      $("testRunListStatus").textContent=error.message||"A repair attempt could not be started.";
      repairButton.disabled=false;
    }
    return;
  }
  const button=event.target.closest("button[data-test-run-id]");
  if(!button)return;
  button.disabled=true;
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/test-runs/${encodeURIComponent(button.dataset.testRunId)}/cancel`,{
      method:"PUT"
    });
    await loadTestRuns(taskId);
  }catch(requestError){
    $("testRunError").textContent=requestError.message||"Test run could not be cancelled.";
    $("testRunError").hidden=false;
  }
});
$("commandForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const form=event.currentTarget,button=$("commandSubmit"),error=$("commandError");
  error.hidden=true;
  if(!form.reportValidity())return;
  const taskId=$("commandTask").value;
  if(!taskId||!state.selectedProjectId){
    error.textContent="Choose an approved or active task.";
    error.hidden=false;
    return;
  }
  let argumentsValue=[];
  try{
    argumentsValue=JSON.parse($("commandArguments").value);
    if(!Array.isArray(argumentsValue)||argumentsValue.some(value=>typeof value!=="string")){
      throw new Error("Arguments must be a JSON array of strings.");
    }
  }catch(parseError){
    error.textContent=parseError.message||"Arguments must be valid JSON.";
    error.hidden=false;
    return;
  }
  button.disabled=true;button.querySelector("span").textContent="Starting…";
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/commands`,{
      method:"POST",
      body:JSON.stringify({
        executable:$("commandExecutable").value,
        arguments:argumentsValue,
        timeoutSeconds:Number($("commandTimeout").value)
      })
    });
    await loadCommandExecutions(taskId);
  }catch(requestError){
    error.textContent=requestError.message||"Command could not be started.";
    error.hidden=false;
  }finally{
    button.disabled=false;button.querySelector("span").textContent="Start command";
  }
});
$("commandItems").addEventListener("click",async event=>{
  const button=event.target.closest("button[data-execution-id]");
  if(!button)return;
  const taskId=$("commandTask").value;
  button.disabled=true;
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/tasks/${encodeURIComponent(taskId)}/commands/${encodeURIComponent(button.dataset.executionId)}/cancel`,{
      method:"PUT"
    });
    await loadCommandExecutions(taskId);
  }catch(requestError){
    $("commandError").textContent=requestError.message||"Command could not be cancelled.";
    $("commandError").hidden=false;
  }
});
$("codebaseForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const form=event.currentTarget,button=$("codebaseSubmit"),error=$("codebaseError");
  error.hidden=true;
  if(!form.reportValidity())return;
  if(!state.selectedProjectId){
    error.textContent="Choose a project before importing a repository.";
    error.hidden=false;
    return;
  }
  const values=new FormData(form);
  button.disabled=true;button.querySelector("span").textContent="Importing…";
  try{
    await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/codebase`,{
      method:"PUT",
      body:JSON.stringify({repositoryUrl:values.get("repositoryUrl")})
    });
    await loadCodebaseInspection();
  }catch(requestError){
    error.textContent=requestError.message||"Repository could not be inspected.";
    error.hidden=false;
  }finally{
    button.disabled=false;button.querySelector("span").textContent="Import and inspect";
  }
});
$("gitRefresh").addEventListener("click",loadGitStatus);
$("gitInitialize").addEventListener("click",async()=>{
  const result=await performGitOperation("/initialize");
  if(result)await loadGitStatus();
});
$("gitShowDiff").addEventListener("click",()=>showGitDiff(false));
$("gitShowStagedDiff").addEventListener("click",()=>showGitDiff(true));
$("gitLoadHistory").addEventListener("click",loadGitHistory);
$("gitLoadPullRequests").addEventListener("click",loadGitPullRequests);
$("gitSuggestMessage").addEventListener("click",async()=>{
  $("gitError").hidden=true;
  try{
    const result=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/version-control/commit-message`);
    $("gitCommitMessage").value=result.message;
  }catch(error){
    $("gitError").textContent=error.message||"Commit message could not be suggested.";
    $("gitError").hidden=false;
  }
});
$("gitBranchForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const name=$("gitBranchName").value.trim();
  if(!name)return;
  const result=await performGitOperation("/branches",{name});
  if(result){event.currentTarget.reset();await loadGitStatus()}
});
$("gitCommitForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const paths=$("gitCommitPaths").value.split(/\r?\n/).map(path=>path.trim()).filter(Boolean);
  if(paths.length===0){
    $("gitError").textContent="Enter at least one project-relative file path to commit.";
    $("gitError").hidden=false;
    return;
  }
  const result=await performGitOperation("/commits",{paths,message:$("gitCommitMessage").value});
  if(result){await loadGitStatus();await loadGitHistory()}
});
$("gitRestoreForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const paths=$("gitRestorePaths").value.split(/\r?\n/).map(path=>path.trim()).filter(Boolean);
  const confirmDiscard=$("gitRestoreConfirm").checked;
  if(!confirmDiscard){
    $("gitError").textContent="Confirm that you want to discard the selected changes.";
    $("gitError").hidden=false;
    return;
  }
  if(!window.confirm("Restore these tracked files and discard their staged and unstaged changes?"))return;
  const sourceRevision=$("gitRestoreRevision").value.trim()||"HEAD";
  const result=await performGitOperation("/restore",{paths,sourceRevision,confirmDiscard});
  if(result){$("gitRestoreConfirm").checked=false;await loadGitStatus()}
});
$("gitConflictForm").addEventListener("submit",async event=>{
  event.preventDefault();
  const path=$("gitConflictPath").value.trim();
  const content=$("gitConflictContent").value;
  const result=await performGitOperation("/conflicts/resolve",{path,content});
  if(result){$("gitConflictContent").value="";await loadGitStatus()}
});
$("gitPush").addEventListener("click",async()=>{
  if(!window.confirm("Push the current branch and its commits to origin?"))return;
  const result=await performGitOperation("/push");
  if(result)await loadGitStatus();
});
$("gitPull").addEventListener("click",async()=>{
  if(!window.confirm("Pull from origin? This may create a merge and require conflict resolution."))return;
  const result=await performGitOperation("/pull");
  if(result){
    await loadGitStatus();
    if(result.conflicts&&result.conflicts.length){
      $("gitConflictPath").value=result.conflicts[0];
      $("gitOperationStatus").textContent=`Resolve these conflicts to continue: ${result.conflicts.join(", ")}`;
    }
  }
});
$("gitPullRequestForm").addEventListener("submit",async event=>{
  event.preventDefault();
  if(!window.confirm("Create a GitHub pull request from the current branch?"))return;
  const request={
    title:$("gitPullRequestTitle").value.trim(),
    baseBranch:$("gitPullRequestBase").value.trim(),
    body:$("gitPullRequestBody").value
  };
  const result=await performGitOperation("/pull-requests",request);
  if(result){event.currentTarget.reset();$("gitPullRequestBase").value="main";await loadGitPullRequests()}
});
$("gitReviewPullRequest").addEventListener("click",async()=>{
  const number=Number($("gitPullRequestNumber").value);
  state.gitReviewToken=null;state.gitReviewNumber=null;$("gitMergePullRequest").disabled=true;
  $("gitError").hidden=true;
  if(!Number.isInteger(number)||number<1){
    $("gitError").textContent="Enter a valid pull-request number.";
    $("gitError").hidden=false;
    return;
  }
  try{
    const review=await api(`/api/v1/projects/${encodeURIComponent(state.selectedProjectId)}/version-control/pull-requests/${number}/review`);
    state.gitReviewToken=review.reviewToken;state.gitReviewNumber=number;
    $("gitMergePullRequest").disabled=false;
    $("gitOutput").textContent=`Reviewing #${review.number} ${review.title}\n${review.headBranch} → ${review.baseBranch}\n\n${review.diff}`;
    $("gitOutput").hidden=false;
  }catch(error){
    $("gitError").textContent=error.message||"Pull-request diff could not be loaded.";
    $("gitError").hidden=false;
  }
});
$("gitMergePullRequest").addEventListener("click",async()=>{
  if(!state.gitReviewToken||!state.gitReviewNumber)return;
  if(!window.confirm("Merge this pull request after reviewing the displayed diff?"))return;
  const result=await performGitOperation(
    `/pull-requests/${state.gitReviewNumber}/merge`,
    {reviewToken:state.gitReviewToken,method:$("gitMergeMethod").value}
  );
  if(result){
    state.gitReviewToken=null;state.gitReviewNumber=null;$("gitMergePullRequest").disabled=true;
    await loadGitStatus();await loadGitPullRequests();
  }
});
$("signOutButton").addEventListener("click",async()=>{
  const button=$("signOutButton");button.disabled=true;
  try{if(state.token)await api("/api/v1/auth/logout",{method:"POST"})}catch(_error){}
  finally{sessionStorage.removeItem(TOKEN_KEY);state.token=null;button.disabled=false;showLoggedOut()}
});
setAuthMode("login");checkHealth();restoreSession();
