package com.smsweb.sms.services.student;

import com.smsweb.sms.services.admin.HolidayService;
import com.smsweb.sms.exceptions.FileFormatException;
import com.smsweb.sms.exceptions.FileSizeLimitExceededException;
import com.smsweb.sms.exceptions.ObjectNotSaveException;
import com.smsweb.sms.helper.FileHandleHelper;
import com.smsweb.sms.models.Users.UserEntity;
import com.smsweb.sms.models.admin.AcademicYear;
import com.smsweb.sms.models.admin.ExamDetails;
import com.smsweb.sms.models.admin.School;
import com.smsweb.sms.models.student.AcademicStudent;
import com.smsweb.sms.models.student.Attendance;
import com.smsweb.sms.models.student.AttendanceConfirmation;
import com.smsweb.sms.repositories.student.AttendanceConfirmationRepository;
import com.smsweb.sms.models.student.ExamResultSummary;
import com.smsweb.sms.models.student.ExamResultCorrectionLog;
import com.smsweb.sms.models.student.Student;
import com.smsweb.sms.repositories.student.AcademicStudentRepository;
import com.smsweb.sms.repositories.student.AttendanceRepository;
import com.smsweb.sms.repositories.student.ExamResultSummaryRepository;
import com.smsweb.sms.repositories.student.ExamResultCorrectionLogRepository;
import com.smsweb.sms.repositories.student.StudentRepository;
import com.smsweb.sms.models.Users.Roles;
import com.smsweb.sms.repositories.users.RoleRepository;
import com.smsweb.sms.repositories.users.UserRepository;
import com.smsweb.sms.services.admin.ExaminationService;
import com.smsweb.sms.services.mobile.FamilyAccountService;
import com.smsweb.sms.services.mobile.PushNotificationService;
import com.smsweb.sms.services.mobile.StudentHealthInfoService;
import com.smsweb.sms.services.users.UserService;
import com.smsweb.sms.models.messaging.SmsMessage;
import com.smsweb.sms.models.messaging.SmsConversation;
import com.smsweb.sms.services.smsmessage.SmsMessageService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Service
public class StudentService {
    public static final Logger log = LoggerFactory.getLogger(StudentService.class);
    private final StudentRepository repository;
    private final AcademicStudentRepository academicStudentRepository;
    private final PasswordEncoder passwordEncoder;
    private final FileHandleHelper fileHandleHelper;
    private final UserService userService;
    private final AttendanceRepository attendanceRepository;
    private final HolidayService holidayService;
    private final ExaminationService examinationService;
    private final ExamResultSummaryRepository examResultSummaryRepository;
    private final UserRepository userRepository;
    private final FamilyAccountService familyAccountService;
    private final RoleRepository roleRepository;
    private final StudentHealthInfoService studentHealthInfoService; // new, mobile-only — feature: student health info
    private final AttendanceConfirmationRepository attendanceConfirmationRepository; // new — Confirm Attendance feature
    private final SmsMessageService smsMessageService; // new — Confirm Attendance absent-student notifications
    private final PsrnService psrnService; // new — per-school sequential PSRN assignment
    private final ExamResultCorrectionLogRepository examResultCorrectionLogRepository; // new — audit trail for admin-only bulk-correct
    private final PushNotificationService pushNotificationService; // new — result-declared push (feature: result-declared push)

    @Autowired
    public StudentService(StudentRepository repository, AcademicStudentRepository academicStudentRepository, PasswordEncoder passwordEncoder, FileHandleHelper fileHandleHelper, UserService userService, AttendanceRepository attendanceRepository, ExaminationService examinationService, ExamResultSummaryRepository examResultSummaryRepository, UserRepository userRepository, FamilyAccountService familyAccountService, RoleRepository roleRepository, StudentHealthInfoService studentHealthInfoService, AttendanceConfirmationRepository attendanceConfirmationRepository, SmsMessageService smsMessageService, PsrnService psrnService, ExamResultCorrectionLogRepository examResultCorrectionLogRepository, PushNotificationService pushNotificationService, HolidayService holidayService) {
        this.repository = repository;
        this.academicStudentRepository = academicStudentRepository;
        this.passwordEncoder = passwordEncoder;
        this.fileHandleHelper = fileHandleHelper;
        this.userService = userService;
        this.attendanceRepository = attendanceRepository;
        this.holidayService = holidayService;
        this.examinationService = examinationService;
        this.examResultSummaryRepository = examResultSummaryRepository;
        this.userRepository = userRepository;
        this.familyAccountService = familyAccountService;
        this.roleRepository = roleRepository;
        this.studentHealthInfoService = studentHealthInfoService;
        this.attendanceConfirmationRepository = attendanceConfirmationRepository;
        this.smsMessageService = smsMessageService;
        this.psrnService = psrnService;
        this.examResultCorrectionLogRepository = examResultCorrectionLogRepository;
        this.pushNotificationService = pushNotificationService;
    }

    /**
     * Fires the "Result Declared" push for every row with a non-blank Result
     * value, right after a batch of ExamResultSummary rows has been saved.
     * Deliberately silent/best-effort — a push failure must never surface as
     * an error on the upload/correction response the admin sees, and
     * PushNotificationService.sendToStudents already swallows its own
     * exceptions, but this method's own list-building is wrapped too.
     */
    private void notifyResultsDeclared(List<ExamResultSummary> savedResults, String examName) {
        try {
            List<AcademicStudent> declaredStudents = new ArrayList<>();
            for (ExamResultSummary ers : savedResults) {
                if (ers.getResult() != null && !ers.getResult().isBlank() && ers.getAcademicStudent() != null) {
                    declaredStudents.add(ers.getAcademicStudent());
                }
            }
            if (declaredStudents.isEmpty()) return;
            String body = "Your " + (examName != null ? examName : "exam") + " result has been declared.";
            pushNotificationService.sendToStudents(
                    declaredStudents, "Result Declared", body, PushNotificationService.TYPE_RESULT);
        } catch (Exception e) {
            log.warn("notifyResultsDeclared failed — push notification skipped", e);
        }
    }

    public List<Student> getAllActiveStudentsOfSchool(Long school_id) {
        log.info("Inside getAllActiveStudentsOfSchool");
        return repository.findAllBySchool_IdAndStatusOrderByStudentNameAsc(school_id, "Active");
    }
    //findAllBySchool_IdAndStatus


    public List<Student> getAllInActiveStudents(Long school_id) {
        log.info("Inside getAllInActiveStudents");
        return repository.findAllBySchool_IdAndStatusOrderByStudentNameAsc(school_id, "Inactive");
    }

    public List<AcademicStudent> getAllInActiveStudentsList(Long school_id) {
        log.info("Inside getAllInActiveStudentsList");
        return academicStudentRepository.findAllBySchool_IdAndStatus(school_id, "Inactive");
    }

    public List<Student> getAllStudents(Long school_id) {
        log.info("Inside getAllStudents");
        return repository.findAllBySchool_IdOrderByStudentNameAsc(school_id);
    }

    public int getAllStudentsCount(Long school_id, Long academic_year_id) {
        log.info("Inside getAllStudentsCount");
        return academicStudentRepository.countAllBySchool_IdAndAcademicYear_IdAndStatus(school_id, academic_year_id, "Active");
    }
    public int getAllInactiveStudentsCount(Long school_id, Long academic_year_id) {
        log.info("Inside getAllInactiveStudentsCount");
        return academicStudentRepository.countAllBySchool_IdAndAcademicYear_IdAndStatus(school_id, academic_year_id, "Inactive");
    }

    public Optional<Student> getStudentDetail(Long student_id, Long school_id) {
        log.info("Inside getStudentDetail");
        return repository.findByIdAndSchool_Id(student_id, school_id);
    }

    public Optional<Student> getStudentDetail(UUID uuid, Long school_id) {
        log.info("Inside getStudentDetail");
        return repository.findByUuidAndStatusAndSchool_Id(uuid, "Active", school_id);
    }
    public Optional<Student> getDeletedStudentDetail(UUID uuid, Long school_id) {
        log.info("Inside getDeletedStudentDetail");
        return repository.findByUuidAndStatusAndSchool_Id(uuid, "Inactive", school_id);
    }

    public List<Student> getAllActiveStudents(String status){
        log.info("Inside getAllActiveStudents");
        return  repository.findAllByStatus(status);
    }

    @Transactional
    public Student saveStudent(Student student, MultipartFile logo, String fileNameOrSchoolCode, Student existingStudent) throws IOException {
        log.info("Inside saveStudent");
        String imageResponse = fileHandleHelper.saveImage("student", logo);
        try{
            boolean proceedFlag = false;
            UserEntity loggedInUser = userService.getLoggedInUser();
            // student_health_info (keyed by AcademicStudent) is now the sole source of
            // truth for height/weight. Capture whatever was submitted on the form here,
            // then null it out on the Student entity itself so it never gets persisted
            // there — applies to both brand-new registrations and re-saves of an
            // existing student that route back through this same method.
            Integer submittedHeight = student.getHeight();
            Integer submittedWeight = student.getWeight();
            student.setHeight(null);
            student.setWeight(null);
            //Saving Student Data
            if(existingStudent==null){
                String regisNo = "SRN-"+fileNameOrSchoolCode;
                student.setRegistrationNo(regisNo);
                // Set username as registration number
                UserEntity userEntity = new UserEntity();
                userEntity.setUsername(regisNo);
                // Generate password
                String password = generatePassword(student.getRegistrationNo(), student.getMobile1());
                userEntity.setPassword(passwordEncoder.encode(password));
                userEntity.setEmail(student.getUserEntity().getEmail());
                userEntity.setEnabled(true);
                // Assign ROLE_STUDENT so the mobile API JWT filter can authenticate them
                Roles studentRole = roleRepository.findByName("ROLE_STUDENT");
                if (studentRole != null) {
                    userEntity.getRoles().add(studentRole);
                }
                UserEntity savedUser = userRepository.save(userEntity);
                student.setUserEntity(savedUser);

                student.setCreatedBy(loggedInUser);
                // PSRN — per-school sequential number, assigned once at creation,
                // never reassigned. See PsrnService for the locking/derivation logic.
                student.setPsrn(psrnService.generateNextPsrn(student.getSchool().getId()));
            } else if(existingStudent!=null){
                if(existingStudent.getPic()!=null && existingStudent.getPic()!=""){
                    student.setPic(existingStudent.getPic());
                    student.setRegistrationNo(existingStudent.getRegistrationNo());
                }
                student.setPsrn(existingStudent.getPsrn());
                student.setUpdatedBy(userService.getLoggedInUser());
            }
            Student savedStudent = repository.save(student);
            if(savedStudent!=null){
                proceedFlag = true;
            }
            if(existingStudent==null){
                AcademicStudent academicStudent = new AcademicStudent();
                academicStudent.setAcademicYear(savedStudent.getAcademicYear());
                academicStudent.setSchool(savedStudent.getSchool());
                academicStudent.setGrade(savedStudent.getGrade());
                academicStudent.setMedium(savedStudent.getMedium());
                academicStudent.setSection(savedStudent.getSection());
                academicStudent.setDescription("Saving at time of student creation.");
                academicStudent.setStudent(savedStudent);
                academicStudent.setCreatedBy(loggedInUser);
                academicStudentRepository.save(academicStudent);
                // New registration → health-info row seeded with the height/weight
                // captured from the registration form (feature: student health info)
                studentHealthInfoService.createBlank(academicStudent, loggedInUser, submittedHeight, submittedWeight);
            }
            boolean foundImageResponse = (imageResponse!=null && imageResponse!="")?true:false;
            if(foundImageResponse && imageResponse.equalsIgnoreCase("Success_no_image")){
                proceedFlag = true;
                if(existingStudent!=null){
                    if(existingStudent.getPic()!=null && existingStudent.getPic()!=""){
                        student.setPic(existingStudent.getPic());
                    }
                }
            } else if(foundImageResponse && imageResponse.equalsIgnoreCase("Either image format not supported or size exceeded 2MB.")){
                throw new FileSizeLimitExceededException("Either image format not supported or size exceeded 2MB.");
            } else if (foundImageResponse && imageResponse.startsWith("Failed to save the image: ")) {
                throw new FileFormatException(imageResponse);
            } else if (foundImageResponse && imageResponse.equalsIgnoreCase("Specified category not valid")) {
                throw new RuntimeException(imageResponse);
            } else{
                student.setPic(imageResponse);
                proceedFlag = true;
            }
            if(proceedFlag){
                savedStudent = repository.save(student);
            }
            // Create or ensure FamilyAccount exists for this mobile number
            if(savedStudent != null && savedStudent.getMobile1() != null && !savedStudent.getMobile1().isBlank()) {
                familyAccountService.createIfAbsent(savedStudent.getMobile1());
            }
            return savedStudent;
        }catch(Exception e){
            log.debug("error while saving Student--"+e.getMessage());
            e.printStackTrace();
        }

        return null;
    }

    public List<Student> searchStudent(String stuname) {
        log.info("Inside searchStudent");
        //TODO - Check the usage of method and fix
        return repository.findAllByStudentNameContainingIgnoreCaseAndSchool_IdAndStatus(stuname, 4L, "Active");
    }

    @Transactional
    public Long updateContact(String contactNo, Long studentId) {
        log.info("Inside updateContact");
        try {
            Student student = repository.findById(studentId).orElse(null);
            if (student != null) {
                student.setMobile1(contactNo);
                student.setUpdatedBy(userService.getLoggedInUser());
                repository.save(student);
                // Ensure FamilyAccount exists and student is linked to the new mobile
                if (contactNo != null && !contactNo.isBlank()) {
                    familyAccountService.createIfAbsent(contactNo);
                }
                return studentId;
            }
        } catch (Exception e) {
            throw new ObjectNotSaveException("Unable to update contact number. Error: " + e.getLocalizedMessage(), e);
        }
        return 0L;
    }

    private String generatePassword(String registrationNo, String mobileNumber) {
        // Extract the last 6 digits of the registration number
        String lastSixDigitsOfRegistrationNo = registrationNo.length() >= 6
                ? registrationNo.substring(registrationNo.length() - 6)
                : registrationNo;

        // Extract the last 4 digits of the mobile number
        String lastFourDigitsOfMobileNumber = mobileNumber != null && mobileNumber.length() >= 4
                ? mobileNumber.substring(mobileNumber.length() - 4)
                : "";

        // Concatenate the two parts to form the password
        return lastSixDigitsOfRegistrationNo + lastFourDigitsOfMobileNumber;
    }

    @Transactional
    public Student editStudentDetails(Student student, MultipartFile logo, String fileNameOrSchoolCode,
                                       Boolean haveHealthIssues, Boolean haveEyeIssue, String healthIssueDescription) throws IOException {
        log.info("Inside editStudentDetails");
        try{
            Student existingStudent = null;
            existingStudent = repository.findById(student.getId()).orElseThrow(()->new RuntimeException("Student not found"));
            if(existingStudent!=null){
                if(!logo.isEmpty()){
                    String imageResponse = fileHandleHelper.saveImage("student", logo);

                    boolean proceedFlag = false;
                    boolean foundImageResponse = (imageResponse!=null && imageResponse!="")?true:false;
                    if(foundImageResponse && imageResponse.equalsIgnoreCase("Either image format not supported or size exceeded 2MB.")){
                        throw new FileSizeLimitExceededException("Either image format not supported or size exceeded 2MB.");
                    } else if (foundImageResponse && imageResponse.startsWith("Failed to save the image: ")) {
                        throw new FileFormatException(imageResponse);
                    } else if (foundImageResponse && imageResponse.equalsIgnoreCase("Specified category not valid")) {
                        throw new RuntimeException(imageResponse);
                    } else{
                        existingStudent.setPic(imageResponse);
                        existingStudent.setRegistrationNo(student.getRegistrationNo());
                        proceedFlag = true;
                    }
                } else{
                    //handle if image not selected but already saved previously
                    if(existingStudent.getPic()!=null){
                        String picnm = existingStudent.getPic();
                        existingStudent.setPic(picnm);
                    }
                }
                existingStudent.setStudentName(student.getStudentName());
                existingStudent.setDob(student.getDob());
                existingStudent.setFatherName(student.getFatherName());
                existingStudent.setFatherOccupation(student.getFatherOccupation());
                existingStudent.setFatherQualification(student.getFatherQualification());
                existingStudent.setMotherName(student.getMotherName());
                existingStudent.setMotherOccupation(student.getMotherOccupation());
                existingStudent.setMotherQualification(student.getMotherQualification());
                existingStudent.setReligion(student.getReligion());
                existingStudent.setNationality(student.getNationality());
                existingStudent.setGender(student.getGender());
                existingStudent.setCategory(student.getCategory());
                existingStudent.setCast(student.getCast());
                existingStudent.setDescription(student.getDescription());
                // Height/weight are NOT written to Student anymore — student_health_info
                // (keyed by AcademicStudent) is the sole source of truth (feature: student
                // health info). See the health-info update block below.
                existingStudent.setBloodGroup(student.getBloodGroup());
                existingStudent.setBodyType(student.getBodyType());
                existingStudent.setAddress(student.getAddress());
                existingStudent.setLandmark(student.getLandmark());
                existingStudent.setProvince(student.getProvince());
                existingStudent.setCity(student.getCity());
                existingStudent.setPincode(student.getPincode());
                existingStudent.setMobile1(student.getMobile1());
                existingStudent.setMobile2(student.getMobile2());
                existingStudent.getUserEntity().setEmail(student.getUserEntity().getEmail());
                existingStudent.setPersonName(student.getPersonName());
                existingStudent.setPersonContact(student.getPersonContact());
                existingStudent.setRelationship(student.getRelationship());
                existingStudent.setStudentType(student.getStudentType());
                existingStudent.setAadharNo(student.getAadharNo());
                // Apaar ID / PEN No are already collected at registration (add-student.html) and
                // updated in bulk via PsrnBulkUpdateService — this is what makes them editable
                // one-at-a-time from the Edit Student screen too (feature: Edit/Show Apaar+PEN).
                existingStudent.setApaarId(student.getApaarId());
                existingStudent.setPenNo(student.getPenNo());
                existingStudent.setUpdatedBy(userService.getLoggedInUser());
                existingStudent = repository.saveAndFlush(existingStudent);
                // Ensure FamilyAccount exists (creates one if mobile changed or new)
                if (existingStudent.getMobile1() != null && !existingStudent.getMobile1().isBlank()) {
                    familyAccountService.createIfAbsent(existingStudent.getMobile1());
                }
                // student_health_info update — resolve the student's current (latest
                // active) enrollment and write height/weight/health-issue fields there
                // instead of onto Student (feature: student health info).
                List<AcademicStudent> activeEnrollments =
                        academicStudentRepository.findAllActiveByStudentIdOrderByIdDesc(existingStudent.getId());
                if (!activeEnrollments.isEmpty()) {
                    studentHealthInfoService.updateForStudent(
                            activeEnrollments.get(0),
                            student.getHeight(),
                            student.getWeight(),
                            Boolean.TRUE.equals(haveHealthIssues),
                            Boolean.TRUE.equals(haveEyeIssue),
                            healthIssueDescription,
                            userService.getLoggedInUser());
                } else {
                    log.warn("editStudentDetails: no active AcademicStudent enrollment found for studentId={}, skipped student_health_info update",
                            existingStudent.getId());
                }
                return existingStudent;
            }

        }catch(Exception e){
            e.printStackTrace();
            throw new ObjectNotSaveException("Unable to update student: "+student.getStudentName()+". Error: " + e.getLocalizedMessage(), e);
        }
        return null;
    }

    /**
     * Resolves the display values for the Edit/Show Student pages' "Physical
     * Information"/"Health Information" sections — height, weight and the
     * health-issue fields all now live in student_health_info (feature:
     * student health info), so this looks them up via the student's latest
     * active AcademicStudent enrollment instead of reading them off Student.
     * Always returns a fully-populated map (defaults when no health-info row
     * exists yet) so callers/templates never have to null-check.
     */
    public Map<String, Object> getStudentHealthInfoForDisplay(Long studentId) {
        log.info("Inside getStudentHealthInfoForDisplay");
        Map<String, Object> map = new HashMap<>();
        map.put("height", null);
        map.put("weight", null);
        map.put("haveHealthIssues", false);
        map.put("haveEyeIssue", false);
        map.put("healthIssueDescription", null);
        List<AcademicStudent> activeEnrollments = academicStudentRepository.findAllActiveByStudentIdOrderByIdDesc(studentId);
        if (!activeEnrollments.isEmpty()) {
            studentHealthInfoService.getByAcademicStudentId(activeEnrollments.get(0).getId()).ifPresent(info -> {
                map.put("height", info.getHeight());
                map.put("weight", info.getWeight());
                map.put("haveHealthIssues", Boolean.TRUE.equals(info.getHaveHealthIssues()));
                map.put("haveEyeIssue", Boolean.TRUE.equals(info.getHaveEyeIssue()));
                map.put("healthIssueDescription", info.getHealthIssueDescription());
            });
        }
        return map;
    }

    public List<AcademicStudent> getAllStudentsByGrade(Long medium, Long grade, Long section, Long academic, Long school){
        log.info("Inside getAllStudentsByGrade");
        return academicStudentRepository.findAllBySchool_IdAndMedium_IdAndGrade_IdAndSection_IdAndAcademicYear_IdAndStatusIgnoreCase(school, medium, grade, section, academic, "Active");
    }

    // Backs the "Student Health Report" filter of Academic Year + Medium + Health
    // (Student.bodyType) - see AcademicStudentRepository.findAllStudentsByMediumAndBodyType.
    public List<AcademicStudent> getAllStudentsByMediumAndBodyType(Long medium, Long academic, Long school, String bodyType){
        log.info("Inside getAllStudentsByMediumAndBodyType");
        return academicStudentRepository.findAllStudentsByMediumAndBodyType(school, academic, medium, bodyType);
    }

    @Transactional
    public String deleteStudent(Long id){
        log.info("Inside deleteStudent");
        String msg = "";
        try{
            List<AcademicStudent> academicList = academicStudentRepository.findAllByStudent_IdAndStatus(id, "Active");

            if(academicList == null || academicList.isEmpty()){
                return "success#####Student not found";
            }
            for(AcademicStudent academicStudent : academicList){
                academicStudent.setStatus(AcademicStudent.STATUS_INACTIVE);
            }
            academicStudentRepository.saveAll(academicList);

            Student student = academicList.get(0).getStudent();

            student.setStatus(Student.STATUS_INACTIVE);
            String remarkString = student.getRemark() + "Deleted At: "+new SimpleDateFormat("dd/MMM/YYYY").format(new Date());
            student.setRemark(remarkString);
            student = repository.save(student);
            msg = "success#####Student: " + student.getStudentName() + " deleted successfully";

        }catch(Exception e){
            msg = "error#####"+e.getLocalizedMessage();
        }
        return msg;
    }

    private void beforeDeleteStudent(AcademicStudent academicStudent){
        log.info("Inside beforeDeleteStudent");
        try {
            //Validate for sibling discount

        }catch(Exception e){
            e.printStackTrace();
        }
    }

    @Transactional
    public String activateStudent(Long id){
        log.info("Inside activateStudent");
        String msg = "";
        try{
            List<AcademicStudent> academicList = academicStudentRepository.findAllByStudent_IdAndStatus(id, "Inactive");

            if(academicList == null || academicList.isEmpty()){
                return "success#####Student not found";
            }
            for(AcademicStudent academicStudent : academicList){
                academicStudent.setStatus(AcademicStudent.STATUS_ACTIVE);
            }
            academicStudentRepository.saveAll(academicList);

            Student student = academicList.get(0).getStudent();

            student.setStatus(Student.STATUS_ACTIVE);
            String remarkString = student.getRemark() + "Activated At: "+new SimpleDateFormat("dd/MMM/YYYY").format(new Date());
            student.setRemark(remarkString);
            student = repository.save(student);
            msg = "success#####Student: " + student.getStudentName() + " activated successfully";

        }catch(Exception e){
            msg = "error#####"+e.getLocalizedMessage();
        }
        return msg;
    }

    @Transactional
    public String uploadSR(List<Map<String, String>> srdata, Long academic, Long school){
        log.info("Inside uploadSR");
        int SRFailCounter = 0, srPassCounter = 0;
        List<AcademicStudent> studentsToSave = new ArrayList<>();
        List<String> failedIds = new ArrayList<>();
        try{
            for (Map<String, String> rowData : srdata) {
                if (rowData.containsKey("SR") && rowData.get("SR")!=null && !rowData.get("SR").isEmpty()) {
                    String uuid = rowData.get("ID#");
                    if (uuid != null && !uuid.isEmpty()) {
                        AcademicStudent academicStudent = academicStudentRepository.findByUuidAndStatusAndAcademicYear_IdAndSchool_Id(
                                UUID.fromString(uuid), "Active", academic, school).orElse(null);

                        if (academicStudent != null) {
                            academicStudent.setClassSrNo(rowData.get("SR"));
                            studentsToSave.add(academicStudent);  // Collect the student for bulk saving
                            srPassCounter++;
                        } else {
                            failedIds.add(uuid);  // Log the failure
                            SRFailCounter++;
                        }
                    } else {
                        failedIds.add("Invalid UUID");
                        SRFailCounter++;
                    }
                } else {
                    SRFailCounter++;
                }
            }

            // Bulk save the students
            academicStudentRepository.saveAll(studentsToSave);
            return "Total SR updated: " + srPassCounter + " and SR not found for: "+SRFailCounter;
        }catch(Exception e){
            e.printStackTrace();
            return "error#####"+e.getLocalizedMessage();
        }
    }

    @Transactional
    public String uploadSRFromTable(Map<String, String> studentData, Long academic, Long school){
        log.info("Inside uploadSRFromTable");
        AtomicInteger SRFailCounter = new AtomicInteger();
        AtomicInteger srPassCounter = new AtomicInteger();
        List<AcademicStudent> studentsToSave = new ArrayList<>();
        List<String> failedIds = new ArrayList<>();
        try{
            studentData.forEach((key, value) -> {
                if(key!=null && value!=null && value!=""){
                    String uuid = key.split("sr_")[1];
                    if (uuid != null && !uuid.isEmpty()) {
                        AcademicStudent academicStudent = academicStudentRepository.findByUuidAndStatusAndAcademicYear_IdAndSchool_Id(
                                UUID.fromString(uuid), "Active", academic, school).orElse(null);

                        if (academicStudent != null) {
                            academicStudent.setClassSrNo(value);
                            studentsToSave.add(academicStudent);  // Collect the student for bulk saving
                            srPassCounter.getAndIncrement();
                        } else {
                            failedIds.add(uuid);  // Log the failure
                            SRFailCounter.getAndIncrement();
                        }
                    } else {
                        failedIds.add("Invalid UUID");
                        SRFailCounter.getAndIncrement();
                    }
                } else{
                    SRFailCounter.getAndIncrement();
                }
            });

            // Bulk save the students
            academicStudentRepository.saveAll(studentsToSave);
            return "Total SR updated: " + srPassCounter + " and SR not found for: "+SRFailCounter;
        }catch(Exception e){
            e.printStackTrace();
            return "error#####"+e.getLocalizedMessage();
        }
    }

    public List getAttendanceDetailsByClass(Long school, Long academic){
        log.info("Inside getAttendanceDetailsByClass");
        try{
            List<Object[]> results = attendanceRepository.findAttendanceSummaryBySchoolAndAcademicYear(school, academic);
            List<Map<String, Object>> summaries = new ArrayList<>();
            for (Object[] row : results) {
                Map<String, Object> summary = new HashMap<>();
                summary.put("mediumName", row[0]);        // Grade Name
                summary.put("gradeName", row[1]);        // Grade Name
                summary.put("sectionName", row[2]);     // Section Name
                summary.put("presentCount", row[3]);    // Present Count
                summary.put("absentCount", row[4]);     // Absent Count
                summaries.add(summary);
            }

            return summaries;

        }catch(Exception e){
            e.printStackTrace();
        }
        return new ArrayList<>();
    }

    /** Backs the "Absent Students Today" drill-down page linked from the Attendance List —
     *  flat list of absent students today across every grade-section, for the export table. */
    public List<Map<String, Object>> getAbsentStudentsToday(Long school, Long academic){
        log.info("Inside getAbsentStudentsToday");
        List<Map<String, Object>> result = new ArrayList<>();
        try{
            List<Attendance> absentList = attendanceRepository.findAllAbsentTodayBySchoolAndAcademicYear(school, academic);
            int i = 1;
            for (Attendance a : absentList) {
                AcademicStudent as = a.getAcademicStudent();
                Map<String, Object> row = new HashMap<>();
                row.put("sno", i++);
                row.put("studentName", as.getStudent() != null ? as.getStudent().getStudentName() : "");
                row.put("classSrNo", as.getClassSrNo() != null ? as.getClassSrNo() : "");
                row.put("fatherName", as.getStudent() != null ? as.getStudent().getFatherName() : "");
                row.put("mediumName", as.getMedium() != null ? as.getMedium().getMediumName() : "");
                row.put("gradeSection", (as.getGrade() != null ? as.getGrade().getGradeName() : "")
                        + (as.getSection() != null ? " - " + as.getSection().getSectionName() : ""));
                row.put("contactNo", as.getStudent() != null ? as.getStudent().getMobile1() : "");
                result.add(row);
            }
        }catch(Exception e){
            e.printStackTrace();
        }
        return result;
    }

    /** Whole-school present/absent totals for today plus current confirmation status —
     *  backs both the Confirm Attendance popup summary and the "Last confirmed by X at
     *  HH:mm" note. A single aggregate query, not a per-record scan. */
    public Map<String, Object> getTodaysAttendanceSummary(Long school, Long academic){
        log.info("Inside getTodaysAttendanceSummary");
        Map<String, Object> summary = new HashMap<>();
        long present = 0, absent = 0;
        try{
            List<Object[]> totalsRows = attendanceRepository.getTodaysAttendanceTotals(school, academic);
            if (totalsRows != null && !totalsRows.isEmpty()) {
                Object[] totals = totalsRows.get(0);
                if (totals != null && totals.length == 2) {
                    present = totals[0] != null ? ((Number) totals[0]).longValue() : 0;
                    absent = totals[1] != null ? ((Number) totals[1]).longValue() : 0;
                }
            }
        }catch(Exception e){
            log.error("Failed to compute today's attendance totals for school={} academic={}", school, academic, e);
        }
        summary.put("presentCount", present);
        summary.put("absentCount", absent);
        summary.put("totalCount", present + absent);

        AttendanceConfirmation confirmation = attendanceConfirmationRepository
                .findBySchool_IdAndAcademicYear_IdAndAttendanceDate(school, academic, LocalDate.now())
                .orElse(null);
        applyConfirmationStatus(summary, confirmation);
        return summary;
    }

    /** Marks today's attendance for this school/academic-year as confirmed — i.e. safe
     *  to publish to parents in the mobile app once MobileAttendanceController is wired
     *  to respect this flag. Upsert: at most one row per day (unique constraint on the
     *  table), a repeat confirm just overwrites who/when on the same row. */
    @Transactional
    public Map<String, Object> confirmTodaysAttendance(School school, AcademicYear academic){
        log.info("Inside confirmTodaysAttendance");
        LocalDate today = LocalDate.now();
        UserEntity loggedInUser = userService.getLoggedInUser();

        AttendanceConfirmation confirmation = attendanceConfirmationRepository
                .findBySchool_IdAndAcademicYear_IdAndAttendanceDate(school.getId(), academic.getId(), today)
                .orElseGet(AttendanceConfirmation::new);

        boolean isNew = confirmation.getId() == null;
        confirmation.setSchool(school);
        confirmation.setAcademicYear(academic);
        confirmation.setAttendanceDate(today);
        confirmation.setConfirmed(true);
        if (isNew) {
            confirmation.setCreatedBy(loggedInUser);
        }
        confirmation.setUpdatedBy(loggedInUser);
        confirmation = attendanceConfirmationRepository.save(confirmation);

        // Notify each absent student's parent once attendance is confirmed (feature: absent
        // student notifications). Only on the FIRST confirm of the day (isNew) — Confirm
        // Attendance is deliberately re-clickable (upserts the same row), and re-sending an
        // absence notice every time an admin re-confirms would spam parents. If attendance
        // gets corrected and re-confirmed later the same day, a newly-absent student added
        // after the first confirm won't get a fresh notice — acceptable trade-off for the
        // common case of confirming once after attendance is finalized.
        if (isNew) {
            sendAbsentStudentNotifications(school, academic, today, loggedInUser);
        }

        Map<String, Object> result = new HashMap<>();
        applyConfirmationStatus(result, confirmation);
        return result;
    }

    /**
     * Sends one bilingual (English + Hindi) absence notice per student marked absent today,
     * saved via the same SmsMessage/SmsConversation mechanism used elsewhere (STUDENT
     * recipient type, MESSAGE_TYPE_NOTIFICATION) — this is what backs the mobile app's
     * Notice/Notification list, same as fee reminders. Best-effort per student: a failure
     * building/saving one student's notice is logged and skipped, it never fails the whole
     * Confirm Attendance action or the confirmation that already got saved above.
     */
    private void sendAbsentStudentNotifications(School school, AcademicYear academic, LocalDate today, UserEntity actor){
        log.info("Inside sendAbsentStudentNotifications");
        try {
            List<Attendance> absentList = attendanceRepository.findAllAbsentTodayBySchoolAndAcademicYear(school.getId(), academic.getId());
            if (absentList == null || absentList.isEmpty()) return;

            String formattedDate = today.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH));

            for (Attendance attendance : absentList) {
                try {
                    AcademicStudent academicStudent = attendance.getAcademicStudent();
                    if (academicStudent == null || academicStudent.getStudent() == null) continue;

                    String studentName = academicStudent.getStudent().getStudentName() != null
                            ? academicStudent.getStudent().getStudentName() : "";
                    String gradeName = academicStudent.getGrade() != null
                            ? academicStudent.getGrade().getGradeName() : "";

                    String content =
                            "Dear parent, your child " + studentName + " of class " + gradeName
                                    + " is absent on " + formattedDate + ". Please send your child regularly.\n"
                                    + "प्रिय अभिभावक आपका पाल्य/पाल्या " + studentName + " कक्षा " + gradeName
                                    + " दिनांक " + formattedDate + " को अनुपस्थित है। कृपया अपने बच्चे को नियमित रूप से विद्यालय भेजें।";

                    SmsConversation conversation = new SmsConversation();
                    conversation.setContent(content);
                    conversation.setInitiatedBy(SmsConversation.INITIATED_BY_SCHOOL);
                    conversation.setSeen(true);
                    conversation.setIsDeleted(false);
                    conversation.setSentAt(new Date());
                    conversation.setHasAttachment(false);
                    conversation.setHaveDocAttachment(false);

                    SmsMessage smsMessage = new SmsMessage();
                    smsMessage.setSmsHeading("Absent Notice");
                    smsMessage.setMessageType(SmsMessage.MESSAGE_TYPE_NOTIFICATION);
                    smsMessage.setRecipientType(SmsMessage.RECIPIENT_TYPE_STUDENT);
                    smsMessage.setResolution(SmsMessage.RESOLUTION_TYPE_UNRESOLVED);
                    smsMessage.setSchool(school);
                    smsMessage.setCreatedBy(actor);
                    smsMessage.setCreatedAt(new Date());
                    smsMessage.setRecipients(Collections.singletonList(academicStudent));
                    smsMessage.setConversations(new ArrayList<>(List.of(conversation)));

                    smsMessageService.saveSmsMessage(smsMessage);
                } catch (Exception perStudentEx) {
                    log.error("Failed to save absent notification for attendance id={}", attendance.getId(), perStudentEx);
                }
            }
        } catch (Exception e) {
            log.error("Failed to send absent-student notifications for school={}, academic={}, date={}", school.getId(), academic.getId(), today, e);
        }
    }

    private static final String BIRTHDAY_NOTICE_HEADING = "Happy Birthday";

    /**
     * Sends one "Happy Birthday" notice per student whose birthday is today, for this
     * school's given academic year (feature: birthday notifications). Called once daily by
     * BirthdayNotificationScheduler — deliberately NOT tied to the Dashboard page load, since
     * HomeController recomputes the same birthday list on every single page view, which would
     * re-notify the same parents every time anyone loads the Dashboard that day.
     *
     * There's no logged-in user in a scheduled job, so school.getCreatedBy() (whoever set up
     * this school/branch) is used as the message's createdBy — the closest available "actor"
     * without inventing a new system-user concept. A school with no createdBy on record is
     * skipped (logged), rather than failing the whole run.
     *
     * Best-effort + defensive per student: skips anyone who already has today's birthday
     * notice (protects against this job somehow running more than once the same day), and a
     * failure on one student is logged and skipped rather than blocking the rest of the batch.
     */
    public void sendTodaysBirthdayNotifications(School school, AcademicYear academic){
        log.info("Inside sendTodaysBirthdayNotifications");
        try {
            UserEntity actor = school.getCreatedBy();
            if (actor == null) {
                log.warn("Skipping birthday notifications for school id={} — no createdBy on record", school.getId());
                return;
            }

            // "Today" computed explicitly in IST — see javadoc on findTodaysBirthdayAcademicStudents()
            // for why (relying on the DB's CURRENT_DATE risked firing this a day early/late).
            String todayMonthDay = LocalDate.now(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("MM-dd"));
            List<AcademicStudent> birthdayStudents = academicStudentRepository
                    .findTodaysBirthdayAcademicStudents(school.getId(), academic.getId(), "Active", todayMonthDay);
            if (birthdayStudents == null || birthdayStudents.isEmpty()) return;

            String schoolName = school.getSchoolName() != null ? school.getSchoolName() : "";

            for (AcademicStudent academicStudent : birthdayStudents) {
                try {
                    if (academicStudent.getStudent() == null) continue;
                    if (smsMessageService.existsTodaysMessageForStudentAndHeading(academicStudent.getId(), BIRTHDAY_NOTICE_HEADING)) {
                        continue;
                    }

                    String studentName = academicStudent.getStudent().getStudentName() != null
                            ? academicStudent.getStudent().getStudentName().toUpperCase() : "";

                    String content = "🎉🎂 Happy Birthday, " + studentName + "! 🎂🎉\n"
                            + "✨ May your birthday ignite the spark of ambition and determination in you 🌟🚀\n\n"
                            + "- " + schoolName;

                    SmsConversation conversation = new SmsConversation();
                    conversation.setContent(content);
                    conversation.setInitiatedBy(SmsConversation.INITIATED_BY_SCHOOL);
                    conversation.setSeen(true);
                    conversation.setIsDeleted(false);
                    conversation.setSentAt(new Date());
                    conversation.setHasAttachment(false);
                    conversation.setHaveDocAttachment(false);

                    SmsMessage smsMessage = new SmsMessage();
                    smsMessage.setSmsHeading(BIRTHDAY_NOTICE_HEADING);
                    smsMessage.setMessageType(SmsMessage.MESSAGE_TYPE_NOTIFICATION);
                    smsMessage.setRecipientType(SmsMessage.RECIPIENT_TYPE_STUDENT);
                    smsMessage.setResolution(SmsMessage.RESOLUTION_TYPE_UNRESOLVED);
                    smsMessage.setSchool(school);
                    smsMessage.setCreatedBy(actor);
                    smsMessage.setCreatedAt(new Date());
                    smsMessage.setRecipients(Collections.singletonList(academicStudent));
                    smsMessage.setConversations(new ArrayList<>(List.of(conversation)));

                    smsMessageService.saveSmsMessage(smsMessage);
                } catch (Exception perStudentEx) {
                    log.error("Failed to save birthday notification for academicStudentId={}", academicStudent.getId(), perStudentEx);
                }
            }
        } catch (Exception e) {
            log.error("Failed to send birthday notifications for school={}, academic={}", school.getId(), academic.getId(), e);
        }
    }

    /** Shared formatting for "who/when confirmed" — a server-side formatted display
     *  string, deliberately not a raw timestamp, so the client never parses a Date
     *  itself (see the +5:30 display bug fixed earlier this session). */
    private void applyConfirmationStatus(Map<String, Object> target, AttendanceConfirmation confirmation){
        boolean confirmed = confirmation != null && confirmation.isConfirmed();
        target.put("alreadyConfirmed", confirmed);
        // Always put these two keys, even when null — Thymeleaf's SpEL map-property
        // access (unlike OGNL) throws EL1008E if a key was never put at all, rather
        // than returning null, so a conditional put here would break the page on
        // first load (before anyone has confirmed today's attendance).
        String confirmedByName = null;
        String confirmedAtDisplay = null;
        if (confirmed) {
            SimpleDateFormat sf = new SimpleDateFormat("dd/MMM/yyyy HH:mm");
            sf.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            UserEntity confirmedBy = confirmation.getUpdatedBy() != null ? confirmation.getUpdatedBy() : confirmation.getCreatedBy();
            confirmedByName = confirmedBy != null ? confirmedBy.getDisplayName() : "-";
            confirmedAtDisplay = confirmation.getLastUpdated() != null ? sf.format(confirmation.getLastUpdated()) : "-";
        }
        target.put("confirmedByName", confirmedByName);
        target.put("confirmedAtDisplay", confirmedAtDisplay);
    }

    public Map getAllStudentsAttendanceByGrade(Long medium, Long gradeId, Long sectionId, Long academicYearId, Long schoolId){
        log.info("Inside getAllStudentsAttendanceByGrade");
        Optional<String> blocked = holidayService.attendanceBlockedReason(academicYearId, schoolId, todayInIndia());
        if (blocked.isPresent()) {
            // The attendance screen shows this message instead of the student list.
            return new HashMap<>(Map.of("academicStudentError", blocked.get()));
        }
        List<Attendance> attendanceList = attendanceRepository.findAllAttendanceSummaryForSchoolAndAcademicAndGrade(gradeId, sectionId, schoolId, academicYearId, medium);
        List<AcademicStudent> academicStudents = academicStudentRepository.findAllBySchool_IdAndMedium_IdAndGrade_IdAndSection_IdAndAcademicYear_IdAndStatusIgnoreCase(schoolId, medium, gradeId, sectionId, academicYearId, "Active");
        Map<String, List> academicAttendanceMap = new HashMap<>();
        if(academicStudents!=null && !academicStudents.isEmpty()){
            List<Map<String, Object>> leanStudents = new ArrayList<>();
            for (AcademicStudent as : academicStudents) {
                leanStudents.add(toLeanAcademicStudentMap(as));
            }
            academicAttendanceMap.put("academicStudents", leanStudents);
        }
        if(attendanceList!=null && !attendanceList.isEmpty()){
            List<Map<String, Object>> leanAttendances = new ArrayList<>();
            for (com.smsweb.sms.models.student.Attendance att : attendanceList) {
                Map<String, Object> attMap = new HashMap<>();
                attMap.put("id", att.getId());
                attMap.put("uuid", att.getUuid());
                attMap.put("isPresent", att.isPresent());
                attMap.put("attendanceDate", att.getAttendanceDate());
                attMap.put("remark", att.getRemark() != null ? att.getRemark() : "");
                if (att.getAcademicStudent() != null) {
                    attMap.put("academicStudent", Map.of("id", att.getAcademicStudent().getId()));
                }
                leanAttendances.add(attMap);
            }
            academicAttendanceMap.put("attendances", leanAttendances);
        }
        return academicAttendanceMap;
    }
    @Transactional
    public String saveStudentsAttendance(List<Map<String, Object>> studentData, AcademicYear academic, School school){
        log.info("Inside saveStudentsAttendance");
        List<Attendance> studentsToSave = new ArrayList<>();
        int failCounter = 0;
        int passCounter = 0;
        try{
            Optional<String> blocked = holidayService.attendanceBlockedReason(academic.getId(), school.getId(), todayInIndia());
            if (blocked.isPresent()) {
                return "error#####" + blocked.get();
            }
            UserEntity loggedInUser = userService.getLoggedInUser();
            for (Map<String, Object> record : studentData){
                boolean isChecked = (Boolean) record.get("isChecked");
                String remark = (String) record.get("remark");
                String uuid = (String) record.get("id");
                if(uuid!=null && !uuid.isEmpty()){
                    AcademicStudent academicStudent = academicStudentRepository.findByUuidAndStatusAndAcademicYear_IdAndSchool_Id(
                            UUID.fromString(uuid), "Active", academic.getId(), school.getId()).orElse(null);
                    if (academicStudent != null){
                        // "Today" is resolved on the DB server (CURDATE()-range), not via a
                        // Java Date built off the JVM's default timezone — see the Javadoc on
                        // findTodaysAttendanceByAcademicStudentId for why that used to matter.
                        Attendance attendanceExist = attendanceRepository.findTodaysAttendanceByAcademicStudentId(academicStudent.getId()).orElse(null);
                        if(attendanceExist!=null){
                            if(attendanceExist.isPresent() != isChecked){
                                attendanceExist.setPresent(isChecked);
                                attendanceExist.setRemark(remark);
                                attendanceExist.setUpdatedBy(loggedInUser);
                                studentsToSave.add(attendanceExist);
                            }
                            // Already recorded for today with the same value — nothing to save,
                            // but still counts as "captured" so the confirmation count matches
                            // what the user actually submitted.
                            passCounter++;
                        } else{
                            Attendance attendance = new Attendance();
                            attendance.setSchool(school);
                            attendance.setAcademicYear(academic);
                            attendance.setAcademicStudent(academicStudent);
                            // attendanceDate is no longer auto-stamped by Hibernate (see
                            // Attendance.attendanceDate javadoc) — set explicitly to "now"
                            // to keep this daily-marking flow's behavior unchanged.
                            attendance.setAttendanceDate(new Date());
                            attendance.setPresent(isChecked);
                            attendance.setRemark(remark);
                            attendance.setCreatedBy(loggedInUser);
                            studentsToSave.add(attendance);
                            passCounter++;
                        }
                    } else{
                        failCounter++;
                    }
                } else{
                    failCounter++;
                }
            }
            // Bulk save the students attendance
            attendanceRepository.saveAll(studentsToSave);
            return "Total Attendance captured: " + passCounter + " and Attendance not captured: "+failCounter;

        }catch(Exception e){
            e.printStackTrace();
            return "error#####"+e.getLocalizedMessage();
        }
    }

    private static LocalDate todayInIndia() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata"));
    }

    /** One entry per student per day; if a day was saved twice, the latest row wins. */
    private Map<UUID, Map<LocalDate, Boolean>> presentByStudentAndDate(List<Attendance> rowsOldestFirst) {
        Map<UUID, Map<LocalDate, Boolean>> result = new HashMap<>();
        for (Attendance row : rowsOldestFirst) {
            LocalDate date = row.getAttendanceDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            result.computeIfAbsent(row.getAcademicStudent().getUuid(), k -> new HashMap<>())
                    .put(date, row.isPresent());
        }
        return result;
    }

    public Date convertToDate(LocalDate localDate) {
        log.info("Inside convertToDate");
        return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
    public List<Map<String, Object>> getMonthlyAttendance(Long mediumId, Long gradeId, Long sectionId, Long schoolId, AcademicYear academicYear, YearMonth yearMonth){
        log.info("Inside getMonthlyAttendance");
        try{
            LocalDate firstDay = yearMonth.atDay(1);
            LocalDate lastDay = yearMonth.atEndOfMonth();

            Set<Integer> sundays = new HashSet<>();
            for (LocalDate date = firstDay; !date.isAfter(lastDay); date = date.plusDays(1)) {
                if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    sundays.add(date.getDayOfMonth());
                }
            }
            Map<LocalDate, String> holidays = holidayService.holidayDates(academicYear.getId(), schoolId, firstDay, lastDay);
            // Only holidays on a weekday change anything: a Sunday is already left out
            Map<Integer, String> holidayByDay = new LinkedHashMap<>();
            holidays.forEach((date, name) -> {
                if (!sundays.contains(date.getDayOfMonth())) {
                    holidayByDay.put(date.getDayOfMonth(), name);
                }
            });

            List<AcademicStudent> students = academicStudentRepository.findAllBySchool_IdAndMedium_IdAndGrade_IdAndSection_IdAndAcademicYear_IdAndStatusIgnoreCase(schoolId, mediumId, gradeId, sectionId, academicYear.getId(), "Active");

            Map<UUID, Map<LocalDate, Boolean>> attendanceByStudent = presentByStudentAndDate(
                    attendanceRepository.findSessionAttendance(students, academicYear.getId(),
                            convertToDate(firstDay), convertToDate(lastDay.plusDays(1))));

            List<Map<String, Object>> attendanceList = new ArrayList<>();

            for (AcademicStudent student : students) {
                Map<String, Object> studentAttendance = new LinkedHashMap<>();

                // Add student details
                studentAttendance.put("studentId", student.getUuid().toString());
                studentAttendance.put("studentName", student.getStudent().getStudentName());
                studentAttendance.put("studentObj", toLeanAcademicStudentMap(student));

                // Initialize all dates as "A" (Absent) except Sundays. Dates that
                // haven't happened yet (later than today) are left as "N" (not
                // yet occurred) instead — a day that hasn't happened can't have
                // an attendance record, so it shouldn't be counted as Absent.
                // Without this, every future date in the current month showed
                // as Absent for every student, badly skewing the Present/Absent/
                // Holiday summary and pie chart until the month was actually over.
                LocalDate today = LocalDate.now();
                for (int i = 1; i <= lastDay.getDayOfMonth(); i++) {
                    if (holidayByDay.containsKey(i)) {
                        studentAttendance.put(String.valueOf(i), "H");
                    } else if (!sundays.contains(i)) {  // Exclude Sundays
                        boolean isFutureDate = firstDay.withDayOfMonth(i).isAfter(today);
                        studentAttendance.put(String.valueOf(i), isFutureDate ? "N" : "A"); // Default: Absent (past/today only)
                    } else{
                        studentAttendance.put(String.valueOf(i), "S");
                    }
                }

                // Populate attendance data: Sundays and holidays stay as they are
                attendanceByStudent.getOrDefault(student.getUuid(), Collections.emptyMap()).forEach((date, present) -> {
                    int day = date.getDayOfMonth();
                    if (!sundays.contains(day) && !holidayByDay.containsKey(day)) {
                        studentAttendance.put(String.valueOf(day), present ? "P" : "A");
                    }
                });
                studentAttendance.put("holidays", holidayByDay);
                studentAttendance.put("notStarted", firstDay.isAfter(today));

                attendanceList.add(studentAttendance);
            }
            return attendanceList;
        }catch(Exception e){
            e.printStackTrace();
        }
        return null;
    }

    /**
     * Annual (whole academic-session) attendance report for a medium/grade/section —
     * backs the "Attendance Report (Annual)" screen under Reports > Student Report.
     *
     * Columns are the academic year's own 12 months in chronological order (e.g. Apr
     * through Mar for an April-starting session), not calendar Jan-Dec — driven by
     * AcademicYear.startDate/endDate, same source of truth used everywhere else a
     * session's date range matters. Each month is still labelled with its plain
     * calendar name (Jan, Feb, ...) for display.
     *
     * One query fetches every attendance row for the whole year (not 12 separate
     * monthly queries) and the results are bucketed by month in memory — same
     * findByAcademicStudentInAndAttendanceDateBetween() repository method
     * getMonthlyAttendance() already uses, just called once with the full-year range.
     */
    public Map<String, Object> getAnnualAttendance(Long mediumId, Long gradeId, Long sectionId, Long schoolId, AcademicYear academicYear){
        log.info("Inside getAnnualAttendance");
        Map<String, Object> result = new LinkedHashMap<>();
        try{
            LocalDate academicStart = academicYear.getStartDate();
            LocalDate academicEnd = academicYear.getEndDate();

            List<YearMonth> academicMonths = new ArrayList<>();
            YearMonth cursor = YearMonth.from(academicStart);
            YearMonth endMonth = YearMonth.from(academicEnd);
            while (!cursor.isAfter(endMonth)) {
                academicMonths.add(cursor);
                cursor = cursor.plusMonths(1);
            }

            List<AcademicStudent> students = academicStudentRepository.findAllBySchool_IdAndMedium_IdAndGrade_IdAndSection_IdAndAcademicYear_IdAndStatusIgnoreCase(
                    schoolId, mediumId, gradeId, sectionId, academicYear.getId(), "Active");

            Map<UUID, Map<LocalDate, Boolean>> attendanceByStudent = presentByStudentAndDate(
                    attendanceRepository.findSessionAttendance(students, academicYear.getId(),
                            convertToDate(academicStart), convertToDate(academicEnd.plusDays(1))));

            // Whole months, as in the working-day totals below
            Map<LocalDate, String> holidays = holidayService.holidayDates(academicYear.getId(), schoolId,
                    academicMonths.get(0).atDay(1), academicMonths.get(academicMonths.size() - 1).atEndOfMonth());

            LocalDate today = LocalDate.now();

            // Working days per month (days in month minus Sundays and holidays) — same for
            // every student, so computed once.
            List<List<String>> holidaysPerMonth = new ArrayList<>();
            int[] workingDaysPerMonth = new int[academicMonths.size()];
            for (int m = 0; m < academicMonths.size(); m++) {
                YearMonth ym = academicMonths.get(m);
                int sundays = 0;
                for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
                    if (d.getDayOfWeek() == DayOfWeek.SUNDAY) sundays++;
                }
                List<String> monthHolidays = holidays.entrySet().stream()
                        .filter(e -> YearMonth.from(e.getKey()).equals(ym) && e.getKey().getDayOfWeek() != DayOfWeek.SUNDAY)
                        .map(e -> e.getKey().getDayOfMonth() + " " + e.getValue())
                        .toList();
                holidaysPerMonth.add(monthHolidays);
                workingDaysPerMonth[m] = ym.lengthOfMonth() - sundays - monthHolidays.size();
            }

            long[] presentSumPerMonth = new long[academicMonths.size()];
            long yearlyPresentAll = 0;
            List<Map<String, Object>> studentRows = new ArrayList<>();

            for (AcademicStudent student : students) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("studentId", student.getUuid().toString());
                row.put("studentName", student.getStudent().getStudentName());
                row.put("srNo", student.getClassSrNo() != null ? student.getClassSrNo() : "");
                row.put("psrn", student.getStudent().getPsrn() != null ? student.getStudent().getPsrn().toString() : "");

                Map<YearMonth, Integer> presentByMonth = new HashMap<>();
                attendanceByStudent.getOrDefault(student.getUuid(), Collections.emptyMap()).forEach((date, isPresent) -> {
                    // Sundays and holidays never count, even if a record exists for one
                    if (isPresent && date.getDayOfWeek() != DayOfWeek.SUNDAY && !holidays.containsKey(date)) {
                        presentByMonth.merge(YearMonth.from(date), 1, Integer::sum);
                    }
                });

                List<Map<String, Object>> months = new ArrayList<>();
                int yearlyPresent = 0;
                int yearlyTotalDays = 0;
                for (int m = 0; m < academicMonths.size(); m++) {
                    YearMonth ym = academicMonths.get(m);
                    int present = presentByMonth.getOrDefault(ym, 0);
                    // A month that hasn't started yet contributes 0 working days so it
                    // doesn't drag the running total down before the year is actually over.
                    boolean isFutureMonth = ym.atDay(1).isAfter(today);
                    int totalDaysForMonth = isFutureMonth ? 0 : workingDaysPerMonth[m];

                    Map<String, Object> monthCell = new LinkedHashMap<>();
                    monthCell.put("month", ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
                    monthCell.put("present", present);
                    monthCell.put("totalDays", totalDaysForMonth);
                    months.add(monthCell);

                    yearlyPresent += present;
                    yearlyTotalDays += totalDaysForMonth;
                    presentSumPerMonth[m] += present;
                }
                row.put("months", months);
                row.put("yearlyPresent", yearlyPresent);
                row.put("yearlyTotalDays", yearlyTotalDays);
                studentRows.add(row);
                yearlyPresentAll += yearlyPresent;
            }

            // Summary block backing the 4 cards (student count, annual average,
            // working days so far, month-wise class-average trend).
            int totalWorkingDaysSoFar = 0;
            List<Map<String, Object>> monthwiseTrend = new ArrayList<>();
            for (int m = 0; m < academicMonths.size(); m++) {
                YearMonth ym = academicMonths.get(m);
                boolean isFutureMonth = ym.atDay(1).isAfter(today);
                int totalDaysForMonth = isFutureMonth ? 0 : workingDaysPerMonth[m];
                totalWorkingDaysSoFar += totalDaysForMonth;
                double avgPercent = (!students.isEmpty() && totalDaysForMonth > 0)
                        ? (presentSumPerMonth[m] * 100.0) / (students.size() * (double) totalDaysForMonth)
                        : 0.0;
                Map<String, Object> trendCell = new LinkedHashMap<>();
                trendCell.put("month", ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
                trendCell.put("avgPercent", Math.round(avgPercent));
                trendCell.put("holidays", holidaysPerMonth.get(m));
                monthwiseTrend.add(trendCell);
            }
            double annualAveragePercent = (!students.isEmpty() && totalWorkingDaysSoFar > 0)
                    ? (yearlyPresentAll * 100.0) / (students.size() * (double) totalWorkingDaysSoFar)
                    : 0.0;

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("totalStudents", students.size());
            summary.put("workingDaysInYear", totalWorkingDaysSoFar);
            summary.put("annualAveragePercent", Math.round(annualAveragePercent));
            summary.put("monthwiseTrend", monthwiseTrend);

            result.put("students", studentRows);
            result.put("summary", summary);
        }catch(Exception e){
            e.printStackTrace();
            result.put("error", e.getLocalizedMessage());
        }
        return result;
    }

    /**
     * Day-by-day attendance detail for ONE student in ONE month — backs the
     * "Edit Student Attendance" screen (Admin/Superadmin only).
     *
     * Each day is classified as Holiday (Sunday — never editable), Future (hasn't
     * happened yet — never editable), Present/Absent (a record already exists —
     * editable, flips the existing row), or NotMarked (no record for this student
     * on a genuine past weekday). A NotMarked day is only "editable" (meaning: can
     * have a new record backfilled) if at least one classmate has an attendance
     * record for that exact date — see AttendanceRepository.existsAnyAttendanceForClassOnDate
     * for why: that's the only way to know the class was actually marked that day
     * rather than the whole day simply never happening for anyone.
     */
    public Map<String, Object> getStudentMonthlyAttendanceDetail(AcademicStudent academicStudent, School school, AcademicYear academicYear, int month, int year){
        log.info("Inside getStudentMonthlyAttendanceDetail");
        Map<String, Object> result = new LinkedHashMap<>();
        try{
            YearMonth yearMonth = YearMonth.of(year, month);
            LocalDate firstDay = yearMonth.atDay(1);
            LocalDate lastDay = yearMonth.atEndOfMonth();
            LocalDate today = LocalDate.now();

            List<Attendance> studentRecords = attendanceRepository.findByAcademicStudentInAndAttendanceDateBetween(
                    List.of(academicStudent), convertToDate(firstDay), convertToDate(lastDay.plusDays(1)));
            Map<LocalDate, String> holidays = holidayService.holidayDates(academicYear.getId(), school.getId(), firstDay, lastDay);
            Map<LocalDate, Attendance> byDate = new HashMap<>();
            for (Attendance a : studentRecords) {
                LocalDate d = a.getAttendanceDate().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                byDate.put(d, a);
            }

            List<Map<String, Object>> days = new ArrayList<>();
            int presentCount = 0;
            int workingDays = 0;

            for (LocalDate d = firstDay; !d.isAfter(lastDay); d = d.plusDays(1)) {
                Map<String, Object> dayMap = new LinkedHashMap<>();
                boolean isSunday = d.getDayOfWeek() == DayOfWeek.SUNDAY;
                boolean isFuture = d.isAfter(today);
                dayMap.put("date", d.toString());
                dayMap.put("dayOfMonth", d.getDayOfMonth());
                dayMap.put("dayName", d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH));

                Attendance rec = byDate.get(d);
                String status;
                boolean editable = false;
                Long attendanceId = null;
                String remark = "";

                if (isSunday) {
                    status = "Holiday";
                } else if (holidays.containsKey(d)) {
                    // Calendar holiday: not a working day and not editable, as in the reports
                    status = "CalendarHoliday";
                    remark = holidays.get(d);
                } else if (isFuture) {
                    status = "Future";
                } else if (rec != null) {
                    status = rec.isPresent() ? "Present" : "Absent";
                    editable = true;
                    attendanceId = rec.getId();
                    remark = rec.getRemark() != null ? rec.getRemark() : "";
                    if (rec.isPresent()) presentCount++;
                    workingDays++;
                } else {
                    boolean classMarked = attendanceRepository.existsAnyAttendanceForClassOnDate(
                            academicStudent.getGrade().getId(), academicStudent.getSection().getId(), academicStudent.getMedium().getId(),
                            school.getId(), academicYear.getId(), convertToDate(d), convertToDate(d.plusDays(1))) > 0;
                    status = "NotMarked";
                    editable = classMarked;
                    workingDays++;
                }

                dayMap.put("status", status);
                dayMap.put("editable", editable);
                dayMap.put("attendanceId", attendanceId);
                dayMap.put("remark", remark);
                days.add(dayMap);
            }

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("present", presentCount);
            summary.put("workingDays", workingDays);
            summary.put("percent", workingDays > 0 ? Math.round((presentCount * 100.0) / workingDays) : 0);

            result.put("days", days);
            result.put("summary", summary);
        }catch(Exception e){
            e.printStackTrace();
            result.put("error", e.getLocalizedMessage());
        }
        return result;
    }

    /**
     * Single-date attendance correction (Admin/Superadmin only) — updates one
     * existing Attendance row, or backfills a brand-new one if the class was
     * genuinely marked that day and only this student's row is missing (see
     * getStudentMonthlyAttendanceDetail's javadoc). Always requires a remark
     * and never touches Sundays or future dates.
     */
    @Transactional
    public Map<String, Object> editStudentAttendanceDay(AcademicStudent academicStudent, School school, AcademicYear academicYear,
                                                          LocalDate date, boolean present, String remark){
        log.info("Inside editStudentAttendanceDay");
        Map<String, Object> result = new LinkedHashMap<>();
        try{
            UserEntity loggedInUser = userService.getLoggedInUser();
            Optional<String> blocked = holidayService.attendanceBlockedReason(academicYear.getId(), school.getId(), date);
            if (blocked.isPresent()) {
                result.put("error", blocked.get());
                return result;
            }
            if (date.isAfter(LocalDate.now())) {
                result.put("error", "Can't edit attendance for a date that hasn't happened yet.");
                return result;
            }
            if (remark == null || remark.trim().isEmpty()) {
                result.put("error", "A remark is required for this correction.");
                return result;
            }

            Date startOfDay = convertToDate(date);
            Date startOfNextDay = convertToDate(date.plusDays(1));

            List<Attendance> existing = attendanceRepository.findByAcademicStudentIdAndDateRange(
                    academicStudent.getId(), startOfDay, startOfNextDay);

            Attendance attendance;
            if (!existing.isEmpty()) {
                attendance = existing.get(0);
                attendance.setPresent(present);
                attendance.setRemark(remark);
                attendance.setUpdatedBy(loggedInUser);
            } else {
                boolean classMarked = attendanceRepository.existsAnyAttendanceForClassOnDate(
                        academicStudent.getGrade().getId(), academicStudent.getSection().getId(), academicStudent.getMedium().getId(),
                        school.getId(), academicYear.getId(), startOfDay, startOfNextDay) > 0;
                if (!classMarked) {
                    result.put("error", "This date was never marked for this class, so a new record can't be backfilled for it.");
                    return result;
                }
                attendance = new Attendance();
                attendance.setSchool(school);
                attendance.setAcademicYear(academicYear);
                attendance.setAcademicStudent(academicStudent);
                attendance.setAttendanceDate(startOfDay);
                attendance.setPresent(present);
                attendance.setRemark(remark);
                attendance.setCreatedBy(loggedInUser);
            }
            attendanceRepository.save(attendance);

            result.put("success", true);
            result.put("attendanceId", attendance.getId());
            result.put("status", present ? "Present" : "Absent");
        }catch(Exception e){
            e.printStackTrace();
            result.put("error", "Update failed: " + e.getLocalizedMessage());
        }
        return result;
    }

    public void getAttendanceSummaryByDates(Date startDate, Date endDate, Long schoolId, Long academicId, Long medium, Long gradeId, Long sectionId){
        log.info("Inside getAttendanceSummaryByDates");
        List<Object[]> results = attendanceRepository.fetchAttendanceSummaryByDate(startDate, endDate, schoolId, gradeId, sectionId, academicId, medium);
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MMM/yyyy");
        if(results!=null && !results.isEmpty()){
            for (Object[] row : results) {
                Date attendanceDate = (Date) row[0];
                Long presentCount = (Long) row[1];
                Long absentCount = (Long) row[2];

            }
        }
    }

    @Transactional
    public String uploadAadhar(List<Map<String, String>> srdata, Long academic, Long school){
        log.info("Inside uploadAadhar");
        int SRFailCounter = 0, srPassCounter = 0;
        List<AcademicStudent> studentsToSave = new ArrayList<>();
        List<Student> students = new ArrayList<>();
        List<String> failedIds = new ArrayList<>();
        try{
            for (Map<String, String> rowData : srdata) {
                if (rowData.containsKey("Aadhar") && rowData.get("Aadhar")!=null && !rowData.get("Aadhar").isEmpty()) {
                    String uuid = rowData.get("ID#");
                    if (uuid != null && !uuid.isEmpty()) {
                        AcademicStudent academicStudent = academicStudentRepository.findByUuidAndStatusAndAcademicYear_IdAndSchool_Id(
                                UUID.fromString(uuid), "Active", academic, school).orElse(null);
                        Student studentObj = academicStudent.getStudent();
                        if (studentObj != null) {
                            studentObj.setAadharNo(rowData.get("Aadhar"));
                            students.add(studentObj);  // Collect the student for bulk saving
                            srPassCounter++;
                        } else {
                            failedIds.add(uuid);  // Log the failure
                            SRFailCounter++;
                        }
                    } else {
                        failedIds.add("Invalid UUID");
                        SRFailCounter++;
                    }
                } else {
                    SRFailCounter++;
                }
            }

            // Bulk save the students
            repository.saveAll(students);
            if(SRFailCounter == srdata.size()){
                return "error#####No aadhar found for update!";
            }
            return "Total Aadhar updated: " + srPassCounter + " and Aadhar not found for: "+SRFailCounter;
        }catch(Exception e){
            e.printStackTrace();
            return "error#####"+e.getLocalizedMessage();
        }
    }

    @Transactional
    public String uploadAadharFromTable(Map<String, String> studentData, Long academic, Long school){
        log.info("Inside uploadAadharFromTable");
        AtomicInteger SRFailCounter = new AtomicInteger();
        AtomicInteger srPassCounter = new AtomicInteger();
        List<Student> studentsToSave = new ArrayList<>();
        List<String> failedIds = new ArrayList<>();
        try{
            studentData.forEach((key, value) -> {
                if(key!=null && value!=null && value!=""){
                    String uuid = key.split("sr_")[1];
                    if (uuid != null && !uuid.isEmpty()) {
                        AcademicStudent academicStudent = academicStudentRepository.findByUuidAndStatusAndAcademicYear_IdAndSchool_Id(
                                UUID.fromString(uuid), "Active", academic, school).orElse(null);
                        Student studentObj = academicStudent.getStudent();
                        if (studentObj != null) {
                            String aadharStr = studentObj.getAadharNo();
                            if(aadharStr==null || !value.equalsIgnoreCase(aadharStr.trim())){
                                if(value.length()==12){
                                    studentObj.setAadharNo(value);
                                    studentsToSave.add(studentObj);
                                    // Collect the student for bulk saving
                                    srPassCounter.getAndIncrement();
                                } else{
                                    SRFailCounter.getAndIncrement();
                                }
                            } else{
                                SRFailCounter.getAndIncrement();
                            }
                        } else {
                            failedIds.add(uuid);  // Log the failure
                            SRFailCounter.getAndIncrement();
                        }
                    } else {
                        failedIds.add("Invalid UUID");
                        SRFailCounter.getAndIncrement();
                    }
                } else{
                    SRFailCounter.getAndIncrement();
                }
            });

            // Bulk save the students
            repository.saveAll(studentsToSave);
            if(SRFailCounter.get() == studentData.size()){
                return "error#####No aadhar found for update!";
            }
            return "success#####Total Aadhar updated: " + srPassCounter + " and Aadhar not found for: "+SRFailCounter;
        }catch (TransactionSystemException ex) {
            Throwable rootCause = ex.getRootCause();
            if (rootCause instanceof ConstraintViolationException) {
                ConstraintViolationException cve = (ConstraintViolationException) rootCause;
                for (ConstraintViolation<?> violation : cve.getConstraintViolations()) {
                    String propertyPath = violation.getPropertyPath().toString();
                    String message = violation.getMessage();
                    if ("aadharNo".equals(propertyPath) && "Aadhar number must be a 12-digit number".equals(message)) {
                        log.warn("Aadhar validation error: {}", message);
                    }
                }
            } else {
                // Handle other types of exceptions
                log.error("Unexpected error updating Aadhar", ex);
            }
            return "---------";
        }catch(Exception e){
            e.printStackTrace();
            return "error#####"+e.getLocalizedMessage();
        }
    }

    public Map getAllStudentsOfActiveSession(Map<String, String> paramsMap, School school, AcademicYear academicYear){
        log.info("Inside getAllStudentsOfActiveSession");
        Map responseMap  = new HashMap();
        try{
            Map<String, Object> finalDataMap = new HashMap<>();
            if(paramsMap!=null && !paramsMap.isEmpty()){
                log.debug("getAllStudentsOfActiveSession paramsMap={}", paramsMap);
                String medium = paramsMap.get("medium");

                List<AcademicStudent> rawList = academicStudentRepository.findAllStudentsDetailsBySession(school.getId(), academicYear.getId(), Long.parseLong(medium));
                if (CollectionUtils.isEmpty(rawList)) {
                    finalDataMap.put("totalStudentCollectionDetails", "No students details found for Medium");
                } else {
                    List<Map<String, Object>> leanList = new ArrayList<>();
                    for (AcademicStudent as : rawList) leanList.add(toLeanAcademicStudentMap(as));
                    finalDataMap.put("totalStudentCollectionDetails", leanList);
                }
            }
            responseMap.put("finalData", finalDataMap);
        }catch(Exception e){
            e.printStackTrace();
            responseMap.put("error", e.getLocalizedMessage());
        }
        return responseMap;
    }

    public Map getAllStudentsOfActiveSessionGrades(Map<String, String> paramsMap, School school, AcademicYear academicYear){
        log.info("Inside getAllStudentsOfActiveSessionGrades");
        Map responseMap  = new HashMap();
        try{
            Map<String, Object> finalDataMap = new HashMap<>();
            if(paramsMap!=null && !paramsMap.isEmpty()){
                log.debug("getAllStudentsOfActiveSessionGrades paramsMap={}", paramsMap);
                String medium = paramsMap.get("medium");
                String section = paramsMap.get("section");
                String grade = paramsMap.get("grade");
                Long academicId = academicYear.getId();
                List<AcademicStudent> rawList = academicStudentRepository.findAllBySchool_IdAndMedium_IdAndGrade_IdAndSection_IdAndAcademicYear_IdAndStatusIgnoreCase(school.getId(),
                        Long.parseLong(medium), Long.parseLong(grade), Long.parseLong(section), academicId, "Active");
                if (CollectionUtils.isEmpty(rawList)) {
                    finalDataMap.put("totalStudentCollectionDetails", "No students details found for selected Grade");
                } else {
                    List<Map<String, Object>> leanList = new ArrayList<>();
                    for (AcademicStudent as : rawList) leanList.add(toLeanAcademicStudentMap(as));
                    finalDataMap.put("totalStudentCollectionDetails", leanList);
                }
            }
            responseMap.put("finalData", finalDataMap);
        }catch(Exception e){
            e.printStackTrace();
            responseMap.put("error", e.getLocalizedMessage());
        }
        return responseMap;
    }

    @Transactional
    public String uploadExamResult(List<Map<String, String>> srdata, AcademicYear academic, School school){
        log.info("Inside uploadExamResult");
        int erFailCounter = 0, erPassCounter = 0;
        List<ExamResultSummary> studentsResultsToSave = new ArrayList<>();
        List<String> failedIds = new ArrayList<>();
        try{
            List<String> requiredFields = Arrays.asList(
                    "Exam Name",
                    "Total Marks",
                    "Obtained Marks",
                    "Percentage(%)",
                    "Division",
                    "Result"
            );
            boolean supportSingleExam = true;
            String examName = "";
            //validating - exam should be unique
            for (Map<String, String> rowData : srdata) {
                if(examName.trim().length()>0){
                    if(!examName.equalsIgnoreCase(rowData.get("Exam Name"))){
                        supportSingleExam = false;
                        break;
                    }
                } else{
                    examName = rowData.get("Exam Name");
                }
            }
            if(supportSingleExam){
                ExamDetails examDetails = examinationService.getExamDetailByName(examName, academic.getId(), school.getId());
                SimpleDateFormat sf = new SimpleDateFormat("dd/MMM/yyyy");
                School schoolObj = null;
                int erDuplicateCounter = 0;
                if(examDetails!=null){
                    // Defense in depth — the review-table UI (ExcelService.checkAndValidateExamResultData)
                    // already flags and excludes duplicates client-side before this endpoint is ever
                    // called, but this endpoint must not silently create a second row if it's ever hit
                    // directly or with a stale/tampered payload. Keyed by student+date (not just
                    // student) so a different result date for the same exam — a genuine resit —
                    // is still allowed to save; only the exact same student+exam+date is blocked.
                    Set<String> existingStudentDateKeys = new HashSet<>();
                    SimpleDateFormat dupKeyFormat = new SimpleDateFormat("dd/MMM/yyyy", Locale.ENGLISH);
                    for (Object[] pair : examResultSummaryRepository.findStudentIdAndResultDateByExamDetailsId(examDetails.getId())) {
                        Long sId = (Long) pair[0];
                        Date d = (Date) pair[1];
                        existingStudentDateKeys.add(sId + "|" + (d != null ? dupKeyFormat.format(d) : ""));
                    }
                    for (Map<String, String> rowData : srdata) {
                        List<String> missingFields = new ArrayList<>();

                        for (String field : requiredFields) {
                            String value = rowData.get(field);
                            if (value == null || value.trim().isEmpty()) {
                                missingFields.add(field);
                            }
                        }

                        if (missingFields.isEmpty()) {
                            String uuid = rowData.get("ID#");
                            if (uuid != null && !uuid.isEmpty()) {
                                // UUID is globally unique — no need to filter by school/academicYear
                                // (avoids mismatch when session academicYear differs from file download time)
                                AcademicStudent academicStudent = academicStudentRepository.findByUuid(
                                        UUID.fromString(uuid)).orElse(null);

                                // Save-side safety net mirroring ExcelService's preview-step check — since
                                // findByUuid is unscoped, guard here too against a row whose matched student
                                // belongs to a different academic year than the one this upload targets (the
                                // Exam Result screen's Session selector). Should already be caught by the
                                // preview step, but this endpoint must not silently save a mismatch if ever
                                // called directly or with a stale/tampered payload.
                                boolean yearMismatch = academicStudent != null && academicStudent.getAcademicYear() != null
                                        && !academicStudent.getAcademicYear().getId().equals(academic.getId());

                                String rowDateKey = academicStudent != null
                                        ? academicStudent.getId() + "|" + rowData.get("Exam Result Date")
                                        : null;
                                if (academicStudent != null && !yearMismatch && existingStudentDateKeys.contains(rowDateKey)) {
                                    erDuplicateCounter++;
                                } else if (academicStudent != null && !yearMismatch) {
                                    ExamResultSummary examResultSummary = new ExamResultSummary();
                                    examResultSummary.setResult(rowData.get("Result"));
                                    examResultSummary.setExamDetails(examDetails);
                                    String examDateStr = rowData.get("Exam Result Date");
                                    Date examDate = (examDateStr != null && !examDateStr.trim().isEmpty())
                                            ? sf.parse(examDateStr) : new Date();
                                    examResultSummary.setExamResultDate(examDate);
                                    examResultSummary.setAcademicStudent(academicStudent);
                                    examResultSummary.setSchool(school);
                                    examResultSummary.setAcademicYear(academic);
                                    examResultSummary.setDivision(rowData.get("Division"));
                                    examResultSummary.setObtainedMarks(Long.parseLong(rowData.get("Obtained Marks")));
                                    examResultSummary.setTotalMarks(Long.parseLong(rowData.get("Total Marks")));
                                    examResultSummary.setPercentageMarks(Double.parseDouble(rowData.get("Percentage(%)")));
                                    examResultSummary.setRemarks(rowData.get("remarks"));
                                    examResultSummary.setCreatedBy(userService.getLoggedInUser());
                                    examResultSummary.setUpdatedBy(userService.getLoggedInUser());

                                    studentsResultsToSave.add(examResultSummary);  // Collect the student for bulk saving
                                    erPassCounter++;
                                } else {
                                    failedIds.add(uuid + (yearMismatch ? " (different academic year)" : ""));  // Log the failure
                                    erFailCounter++;
                                }
                            } else {
                                failedIds.add("Invalid UUID");
                                erFailCounter++;
                            }
                        } else {
                            erFailCounter++;
                        }
                    }
                    // Bulk save the students
                    if (!studentsResultsToSave.isEmpty()) {
                        examResultSummaryRepository.saveAll(studentsResultsToSave);
                        // feature: result-declared push — this insert-only upload path IS
                        // the "declare results" moment, so every row here is a first-time
                        // declaration (uploadExamResult never overwrites an existing row —
                        // see the duplicate-key check above).
                        notifyResultsDeclared(studentsResultsToSave, examName);
                    }
                    String msg = "Total Results updated: " + erPassCounter + ", not found: " + erFailCounter
                            + ", duplicates skipped: " + erDuplicateCounter;
                    if (!failedIds.isEmpty()) {
                        log.warn("Exam result upload — UUIDs not matched: {}", failedIds);
                    }
                    if (erPassCounter == 0) {
                        return "error#####" + msg + ". Check if UUIDs in the file match current school and academic year.";
                    }
                    return msg;
                } else{
                    return "error#####Examination name not found. Kindly check your examination name!";
                }
            } else{
                return "error#####Different exam results found, please re-check!";
            }

        }catch(Exception e){
            e.printStackTrace();
            return "error#####"+e.getLocalizedMessage();
        }
    }

    /**
     * Admin/SuperAdmin-only bulk correction (grade-wise). Unlike
     * uploadExamResult (insert-only, blocked on duplicates), this upserts:
     * a student with no existing result for this exam+date gets a fresh row
     * inserted; a student with an existing result gets it updated ONLY if at
     * least one value actually differs (unchanged rows are skipped entirely
     * — no write, no audit entry). Every insert/update from one call shares
     * a batch id and is written to ExamResultCorrectionLog before/alongside
     * being applied, so the change stays traceable.
     *
     * Percentage/Division/Result are trusted from the file, exactly like
     * uploadExamResult — this app has no server-side calculation to derive
     * them from the marks, so introducing one here (but not in the regular
     * upload) would make the two paths inconsistent.
     *
     * Caller (StudentRestController) is responsible for the
     * @PreAuthorize("hasAnyRole('ROLE_ADMIN','ROLE_SUPERADMIN')") gate —
     * this method does not re-check the role itself.
     */
    @Transactional
    public String bulkCorrectExamResult(List<Map<String, String>> srdata, AcademicYear academic, School school, String reason){
        log.info("Inside bulkCorrectExamResult");
        if(reason == null || reason.trim().isEmpty()){
            return "error#####A reason is required for a bulk correction.";
        }
        if(srdata == null || srdata.isEmpty()){
            return "error#####No rows to save.";
        }
        int failCounter = 0, unchangedCounter = 0;
        List<String> failedIds = new ArrayList<>();
        String batchId = UUID.randomUUID().toString();
        try{
            List<String> requiredFields = Arrays.asList("Exam Name", "Total Marks", "Obtained Marks", "Percentage(%)", "Division", "Result");
            boolean supportSingleExam = true;
            String examName = "";
            for (Map<String, String> rowData : srdata) {
                if(examName.trim().length()>0){
                    if(!examName.equalsIgnoreCase(rowData.get("Exam Name"))){
                        supportSingleExam = false;
                        break;
                    }
                } else{
                    examName = rowData.get("Exam Name");
                }
            }
            if(!supportSingleExam){
                return "error#####Different exam results found, please re-check!";
            }
            ExamDetails examDetails = examinationService.getExamDetailByName(examName, academic.getId(), school.getId());
            if(examDetails == null){
                return "error#####Examination name not found. Kindly check your examination name!";
            }

            SimpleDateFormat sf = new SimpleDateFormat("dd/MMM/yyyy");
            SimpleDateFormat keyFormat = new SimpleDateFormat("dd/MMM/yyyy", Locale.ENGLISH);

            // Existing rows for this exam, keyed exactly like the preview step
            // (ExcelService.checkAndClassifyBulkCorrectionData) so a row
            // classified as UPDATE there resolves to the same row here.
            Map<String, ExamResultSummary> existingByStudentDateKey = new HashMap<>();
            for(ExamResultSummary existing : examResultSummaryRepository.findByExamDetailsId(examDetails.getId())){
                if(existing.getAcademicStudent() == null) continue;
                String key = existing.getAcademicStudent().getId() + "|" + (existing.getExamResultDate() != null ? keyFormat.format(existing.getExamResultDate()) : "");
                existingByStudentDateKey.put(key, existing);
            }

            UserEntity loggedInUser = userService.getLoggedInUser();

            List<ExamResultSummary> newSummaries = new ArrayList<>();
            List<ExamResultCorrectionLog> newSummaryLogs = new ArrayList<>(); // same index order as newSummaries
            List<ExamResultSummary> updatedSummaries = new ArrayList<>();
            List<ExamResultCorrectionLog> updateLogs = new ArrayList<>();

            for (Map<String, String> rowData : srdata) {
                List<String> missingFields = new ArrayList<>();
                for (String field : requiredFields) {
                    String value = rowData.get(field);
                    if (value == null || value.trim().isEmpty()) {
                        missingFields.add(field);
                    }
                }
                if(!missingFields.isEmpty()){
                    failCounter++;
                    continue;
                }
                String uuid = rowData.get("ID#");
                if(uuid == null || uuid.isEmpty()){
                    failedIds.add("Invalid UUID");
                    failCounter++;
                    continue;
                }
                AcademicStudent academicStudent;
                try{
                    academicStudent = academicStudentRepository.findByUuid(UUID.fromString(uuid)).orElse(null);
                }catch(IllegalArgumentException iae){
                    academicStudent = null;
                }
                if(academicStudent == null){
                    failedIds.add(uuid);
                    failCounter++;
                    continue;
                }
                // Same safety net as the preview step (ExcelService.checkAndClassifyBulkCorrectionData)
                // and uploadExamResult — findByUuid is unscoped, so verify the matched student actually
                // belongs to the academic year this bulk-correction targets before saving anything.
                if(academicStudent.getAcademicYear() != null && !academicStudent.getAcademicYear().getId().equals(academic.getId())){
                    failedIds.add(uuid + " (different academic year)");
                    failCounter++;
                    continue;
                }
                Long total, obtained;
                try{
                    total = Long.parseLong(rowData.get("Total Marks"));
                    obtained = Long.parseLong(rowData.get("Obtained Marks"));
                }catch(NumberFormatException nfe){
                    failedIds.add(uuid);
                    failCounter++;
                    continue;
                }
                if(obtained > total){
                    failedIds.add(uuid);
                    failCounter++;
                    continue;
                }

                String examDateStr = rowData.get("Exam Result Date");
                Date examDate = (examDateStr != null && !examDateStr.trim().isEmpty()) ? sf.parse(examDateStr) : new Date();
                String rowDateKey = academicStudent.getId() + "|" + (examDateStr != null ? examDateStr.trim() : "");
                ExamResultSummary existing = existingByStudentDateKey.get(rowDateKey);

                Double percentage;
                try{
                    percentage = Double.parseDouble(rowData.get("Percentage(%)"));
                }catch(NumberFormatException nfe){
                    percentage = null;
                }
                String division = rowData.get("Division");
                String resultVal = rowData.get("Result");
                String remarks = rowData.get("remarks");

                if(existing == null){
                    ExamResultSummary examResultSummary = new ExamResultSummary();
                    examResultSummary.setResult(resultVal);
                    examResultSummary.setExamDetails(examDetails);
                    examResultSummary.setExamResultDate(examDate);
                    examResultSummary.setAcademicStudent(academicStudent);
                    examResultSummary.setSchool(school);
                    examResultSummary.setAcademicYear(academic);
                    examResultSummary.setDivision(division);
                    examResultSummary.setObtainedMarks(obtained);
                    examResultSummary.setTotalMarks(total);
                    examResultSummary.setPercentageMarks(percentage);
                    examResultSummary.setRemarks(remarks);
                    examResultSummary.setCreatedBy(loggedInUser);
                    examResultSummary.setUpdatedBy(loggedInUser);

                    ExamResultCorrectionLog logEntry = new ExamResultCorrectionLog();
                    logEntry.setBatchId(batchId);
                    logEntry.setChangeType("INSERT");
                    logEntry.setNewTotalMarks(total);
                    logEntry.setNewObtainedMarks(obtained);
                    logEntry.setNewPercentageMarks(percentage);
                    logEntry.setNewDivision(division);
                    logEntry.setNewResult(resultVal);
                    logEntry.setReason(reason);
                    logEntry.setCorrectedBy(loggedInUser);

                    newSummaries.add(examResultSummary);
                    newSummaryLogs.add(logEntry);
                } else {
                    boolean changed = !Objects.equals(existing.getTotalMarks(), total)
                            || !Objects.equals(existing.getObtainedMarks(), obtained)
                            || !percentageMatches(existing.getPercentageMarks(), percentage)
                            || !valueMatches(existing.getDivision(), division)
                            || !valueMatches(existing.getResult(), resultVal)
                            || !valueMatches(existing.getRemarks(), remarks);
                    if(!changed){
                        unchangedCounter++;
                        continue;
                    }

                    ExamResultCorrectionLog logEntry = new ExamResultCorrectionLog();
                    logEntry.setExamResultSummary(existing);
                    logEntry.setBatchId(batchId);
                    logEntry.setChangeType("UPDATE");
                    logEntry.setOldTotalMarks(existing.getTotalMarks());
                    logEntry.setOldObtainedMarks(existing.getObtainedMarks());
                    logEntry.setOldPercentageMarks(existing.getPercentageMarks());
                    logEntry.setOldDivision(existing.getDivision());
                    logEntry.setOldResult(existing.getResult());
                    logEntry.setNewTotalMarks(total);
                    logEntry.setNewObtainedMarks(obtained);
                    logEntry.setNewPercentageMarks(percentage);
                    logEntry.setNewDivision(division);
                    logEntry.setNewResult(resultVal);
                    logEntry.setReason(reason);
                    logEntry.setCorrectedBy(loggedInUser);

                    existing.setTotalMarks(total);
                    existing.setObtainedMarks(obtained);
                    existing.setPercentageMarks(percentage);
                    existing.setDivision(division);
                    existing.setResult(resultVal);
                    existing.setRemarks(remarks);
                    existing.setUpdatedBy(loggedInUser);

                    updatedSummaries.add(existing);
                    updateLogs.add(logEntry);
                }
            }

            if(!newSummaries.isEmpty()){
                examResultSummaryRepository.saveAll(newSummaries); // populates generated ids in place
                for(int i = 0; i < newSummaries.size(); i++){
                    newSummaryLogs.get(i).setExamResultSummary(newSummaries.get(i));
                }
                // feature: result-declared push — only newSummaries (brand-new rows)
                // count as a first declaration; updatedSummaries are corrections to an
                // already-declared result and must NOT re-notify the parent.
                notifyResultsDeclared(newSummaries, examName);
            }
            if(!updatedSummaries.isEmpty()){
                examResultSummaryRepository.saveAll(updatedSummaries);
            }
            List<ExamResultCorrectionLog> allLogs = new ArrayList<>();
            allLogs.addAll(newSummaryLogs);
            allLogs.addAll(updateLogs);
            if(!allLogs.isEmpty()){
                examResultCorrectionLogRepository.saveAll(allLogs);
            }

            if(!failedIds.isEmpty()){
                log.warn("Bulk-correct exam result — rows skipped/failed for UUIDs: {}", failedIds);
            }
            String msg = "Inserted: " + newSummaries.size() + ", updated: " + updatedSummaries.size()
                    + ", unchanged (skipped): " + unchangedCounter + ", failed: " + failCounter;
            if(newSummaries.isEmpty() && updatedSummaries.isEmpty() && failCounter > 0){
                return "error#####" + msg + ". Check if UUIDs in the file match current school and academic year.";
            }
            return msg;

        }catch(Exception e){
            e.printStackTrace();
            return "error#####"+e.getLocalizedMessage();
        }
    }

    private boolean valueMatches(String existingValue, String newValue){
        String a = existingValue == null ? "" : existingValue.trim();
        String b = newValue == null ? "" : newValue.trim();
        return a.equals(b);
    }

    private boolean percentageMatches(Double existingValue, Double newValue){
        if(existingValue == null && newValue == null) return true;
        if(existingValue == null || newValue == null) return false;
        return Math.abs(existingValue - newValue) < 0.0001;
    }

    public List<ExamResultSummary> getExamResultsForStudents(Long medium, Long grade, Long section, Long exam, Long academic, Long school){
        log.info("Inside getExamResultsForStudents");
        // exam param is now ExamDetails.id (dropdown was changed to send ExamDetails.id directly)
        ExamDetails examDetails = examinationService.getExamDetailByDetailsId(exam);
        if (examDetails == null) return java.util.Collections.emptyList();
        List<ExamResultSummary> examResultSummaries = examResultSummaryRepository.getExamResultSummariesBy(school, academic, medium, grade, section, examDetails);
        log.debug("getExamResultsForStudents result size={}", examResultSummaries.size());
        return examResultSummaries;
    }

    /**
     * View result screen. Same match rules as getExamResultsForStudents —
     * school + selected session + medium/grade/section (read off each
     * result's linked academic_student, since exam_result_summary itself has
     * no grade/medium/section columns) + the exact exam — but backed by
     * findExamResultDetailsForView, which JOIN FETCHes the student and exam
     * name in the same query instead of lazy-loading them per row.
     */
    public List<ExamResultSummary> getExamResultsForView(Long medium, Long grade, Long section, Long exam, Long academic, Long school){
        log.info("Inside getExamResultsForView");
        ExamDetails examDetails = examinationService.getExamDetailByDetailsId(exam);
        if (examDetails == null) return java.util.Collections.emptyList();
        List<ExamResultSummary> examResultSummaries = examResultSummaryRepository.findExamResultDetailsForView(school, academic, medium, grade, section, examDetails.getId());
        log.debug("getExamResultsForView result size={}", examResultSummaries.size());
        return examResultSummaries;
    }

    public List getAttendanceDetailsCollectedByClass(Long school, Long academic){
        log.info("Inside getAttendanceDetailsCollectedByClass");
        try{
            List<Object[]> results = attendanceRepository.findAttendanceCollectedSummaryBySchoolAndAcademicYear(school, academic);
            List<Map<String, Object>> summaries = new ArrayList<>();
            for (Object[] row : results) {
                Map<String, Object> summary = new HashMap<>();
                summary.put("mediumName", row[0]);        // Grade Name
                summary.put("gradeName", row[1]);        // Grade Name
                summary.put("presentCount", row[2]);    // Present Count
                summary.put("absentCount", row[3]);     // Absent Count
                summaries.add(summary);
            }
            return summaries;

        }catch(Exception e){
            e.printStackTrace();
        }
        return new ArrayList<>();
    }

    public Map getPieChartData(Long school, Long academic, int totalActiveStudents){
        log.info("Inside getPieChartData");
        try{
            Map<String, Object> chartData = new HashMap<>();
            //1. Total Active Student, 2. Total SR, 3. Total Aadhaar, 4. Total Absent, 5. Total Boys/Girls Absent, 6. Total Boys/Girls
            int girlsCount = academicStudentRepository.countAllBySchool_IdAndAcademicYear_IdAndStatusAndStudent_Gender(school, academic, "Active","Female");
            int boysCount = academicStudentRepository.countAllBySchool_IdAndAcademicYear_IdAndStatusAndStudent_Gender(school, academic, "Active","Male");
            int noPreferenceCount = totalActiveStudents - (boysCount + girlsCount);

            int aadharCount = academicStudentRepository.countWhereAadharNoIsPresent(school, academic, "Active");
            int srCount = academicStudentRepository.countAllBySchool_IdAndAcademicYear_IdAndStatusAndClassSrNoIsNotNull(school, academic, "Active");
            int totalStudentPresentToday = attendanceRepository.countAllBySchool_IdAndAcademicYear_IdAndAcademicStudent_StatusAndIsPresentAndAttendanceDate(school, academic, "Active", true, new Date());
            log.debug("getPieChartData counts - girls={}, aadhar={}, sr={}", girlsCount, aadharCount, srCount);
            chartData.put("totalAadhaarCount", aadharCount);
            chartData.put("totalSRCount", srCount);
            chartData.put("totalAbsentCount", (totalActiveStudents-totalStudentPresentToday));
            chartData.put("totalGirlsCount", girlsCount);
            chartData.put("totalBoysCount", boysCount);
            chartData.put("totalNPCount", noPreferenceCount);

            //Counting gender-wise
            int girlsPresentCount = attendanceRepository.countPresentStudentsByGenderToday(school, academic, "Active", "Female");
            int boysPresentCount = attendanceRepository.countPresentStudentsByGenderToday(school, academic, "Active", "Male");
            int noPreferencePresentCount = attendanceRepository.countPresentStudentsByGenderToday(school, academic, "Active", "No_Preference");

            chartData.put("totalGirlsAbsent", (girlsCount-girlsPresentCount));
            chartData.put("totalBoysAbsent", (boysCount-boysPresentCount));
            chartData.put("totalNPAbsent", (noPreferenceCount-noPreferencePresentCount));

            return chartData;
        }catch(Exception e){
            e.printStackTrace();
        }
        return new HashMap();
    }

    private String getStudentCountByGender(Long school, Long academic, int totalActiveStudents){
        try{
            int boyCount = academicStudentRepository.countAllBySchool_IdAndAcademicYear_IdAndStatusAndStudent_Gender(school, academic, "Active","Male");
            int girlCount = academicStudentRepository.countAllBySchool_IdAndAcademicYear_IdAndStatusAndStudent_Gender(school, academic, "Active","Female");
            int otherCount = totalActiveStudents - (boyCount + girlCount);
            return "BSC_"+boyCount+"###GSC_"+girlCount+"###NPSC_"+otherCount;
        }catch(Exception e){
            e.printStackTrace();
        }
        return null;
    }

    public List<String[]> getComingBirthDays(Long school, Long academic){
        log.info("Inside getComingBirthDays");
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MMM/yyyy");
        List<String[]> dataList = new ArrayList<>();
        try{
            // "Today" computed explicitly in IST and passed to the query — see javadoc on
            // findTodaysBirthdays() for why (CURDATE() was returning tomorrow's date).
            String todayMonthDay = LocalDate.now(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("MM-dd"));
            // Today's birthdays only — also returns grade and section
            List<Object[]> stuDobList = academicStudentRepository.findTodaysBirthdays(school, academic, "Active", todayMonthDay);
            if(!stuDobList.isEmpty()){
                for(Object[] dd : stuDobList){
                    // dob is now a plain SQL DATE column, returned as java.sql.Date — no
                    // timezone conversion involved (java.sql.Date doesn't even support
                    // toInstant()), so this is a direct, unambiguous conversion.
                    LocalDate dob = ((java.sql.Date) dd[0]).toLocalDate();
                    String formattedDob = dob.format(formatter);
                    String studentName = (String) dd[1];
                    String gradeName   = dd[2] != null ? (String) dd[2] : "";
                    String sectionName = dd[3] != null ? (String) dd[3] : "";
                    String[] dobList = new String[4];
                    dobList[0] = formattedDob;
                    dobList[1] = studentName;
                    dobList[2] = gradeName;
                    dobList[3] = sectionName;
                    dataList.add(dobList);
                }
            }
            return dataList;
        }catch(Exception e){
            e.printStackTrace();
        }
        return new ArrayList<>();
    }

    // ── Mobile API ────────────────────────────────────────────────────────────

    /**
     * Returns all attendance records for a single student within a date range.
     * Used by the mobile monthly calendar view.
     */
    public List<Attendance> getStudentAttendanceForMonth(Long academicStudentId, Date startDate, Date endDate) {
        log.info("Inside getStudentAttendanceForMonth");
        return attendanceRepository.findByAcademicStudentIdBetweenDates(academicStudentId, startDate, endDate);
    }

    /**
     * Returns all attendance records for a single student for the full academic year.
     * Used by the mobile yearly bar-chart view.
     */
    public List<Attendance> getStudentAttendanceForYear(Long academicStudentId, Long academicYearId) {
        log.info("Inside getStudentAttendanceForYear");
        return attendanceRepository.findByAcademicStudentIdAndAcademicYearId(academicStudentId, academicYearId);
    }

    /**
     * Returns all exam results for a single student in the current academic year.
     * Used by the mobile Results screen.
     */
    public List<ExamResultSummary> getStudentExamResults(Long academicStudentId, Long schoolId, Long academicYearId) {
        log.info("Inside getStudentExamResults");
        return examResultSummaryRepository.findByAcademicStudentIdAndSchoolIdAndAcademicYearId(
                academicStudentId, schoolId, academicYearId);
    }

    /**
     * Returns a DataTables server-side JSON payload.
     * Called by GET /student/student/data
     */
    /**
     * academicYearId is required for the non-superadmin path (used both to
     * scope which students appear — see StudentRepository.searchBySchool —
     * and to look up their Grade-Section/SR for display) and is ignored
     * entirely when superAdmin is true: superadmin has no single "current"
     * academic year (BaseController can't resolve one without a school in
     * session), so that list intentionally stays exactly as it was before —
     * no join, no Grade-Section/SR columns, unchanged filtering.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getStudentsPage(boolean superAdmin, Long schoolId, Long academicYearId,
                                               int draw, int start, int length,
                                               String search, int sortCol, String sortDir) {
        log.info("Inside getStudentsPage");
        // Map DataTable column index → entity field name. The two column
        // layouts differ (superadmin has no Grade-Section/SR/Actions
        // columns), so the index-to-field mapping must branch by role too.
        String sortField;
        if (superAdmin) {
            sortField = switch (sortCol) {
                case 1  -> "registrationDate";
                case 2  -> "motherName";
                case 3  -> "fatherName";
                case 4  -> "aadharNo";
                case 5  -> "religion";
                case 7  -> "mobile1";
                case 9  -> "address";
                default -> "studentName";
            };
        } else {
            sortField = switch (sortCol) {
                case 3  -> "registrationDate";
                case 4  -> "motherName";
                case 5  -> "fatherName";
                case 6  -> "aadharNo";
                case 7  -> "religion";
                case 9  -> "mobile1";
                case 11 -> "address";
                default -> "studentName";
            };
        }

        Sort.Direction direction = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        int pageSize = (length > 0) ? length : 25;
        int pageNum  = start / pageSize;
        Pageable pageable = PageRequest.of(pageNum, pageSize, Sort.by(direction, sortField));
        String q = (search == null) ? "" : search.trim();

        Page<Student> page;
        long totalRecords;

        if (superAdmin) {
            totalRecords = repository.countAllActive();
            page = repository.searchAll(q, pageable);
        } else {
            totalRecords = repository.countActiveBySchool(schoolId, academicYearId);
            page = repository.searchBySchool(schoolId, academicYearId, q, pageable);
        }

        // Grade-Section/SR — non-superadmin only, one batch query for the
        // whole page instead of N+1. Keyed by studentId; every student on
        // this page is guaranteed to have exactly one matching row here
        // (that's what searchBySchool's EXISTS clause already required).
        Map<Long, String[]> gradeSectionSrByStudentId = new HashMap<>();
        if (!superAdmin && !page.getContent().isEmpty()) {
            List<Long> studentIds = page.getContent().stream().map(Student::getId).collect(Collectors.toList());
            for (Object[] row : repository.findGradeSectionSrByStudentIdsAndYear(studentIds, academicYearId)) {
                Long studentId = ((Number) row[0]).longValue();
                String gradeName = row[1] != null ? row[1].toString() : "";
                String sectionName = row[2] != null ? row[2].toString() : "";
                String classSrNo = row[3] != null ? row[3].toString() : "";
                gradeSectionSrByStudentId.put(studentId, new String[]{ gradeName + "-" + sectionName, classSrNo });
            }
        }

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MMM/yyyy");
        List<Map<String, Object>> data = page.getContent().stream().map(s -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("studentName",     s.getStudentName()     != null ? s.getStudentName()     : "");
            row.put("uuid",            s.getUuid());
            if (!superAdmin) {
                String[] gradeSectionSr = gradeSectionSrByStudentId.get(s.getId());
                row.put("gradeSection", gradeSectionSr != null ? gradeSectionSr[0] : "");
                row.put("sr",           gradeSectionSr != null ? gradeSectionSr[1] : "");
            }
            row.put("registrationDate", s.getRegistrationDate() != null ? sdf.format(s.getRegistrationDate()) : "");
            row.put("motherName",      s.getMotherName()      != null ? s.getMotherName()      : "");
            row.put("fatherName",      s.getFatherName()      != null ? s.getFatherName()      : "");
            row.put("aadharNo",        s.getAadharNo()        != null ? s.getAadharNo()        : "");
            row.put("religion",        s.getReligion()        != null ? s.getReligion()        : "");
            row.put("castName",        s.getCast() != null && s.getCast().getCastName() != null ? s.getCast().getCastName() : "");
            row.put("mobile1",         s.getMobile1()         != null ? s.getMobile1()         : "");
            row.put("email",           s.getUserEntity() != null && s.getUserEntity().getEmail() != null ? s.getUserEntity().getEmail() : "");
            row.put("address",         s.getAddress()         != null ? s.getAddress()         : "");
            row.put("id",              s.getId());
            return row;
        }).collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draw",            draw);
        result.put("recordsTotal",    totalRecords);
        result.put("recordsFiltered", page.getTotalElements());
        result.put("data",            data);
        return result;
    }

    public List getAbsentSummaryGradewise(Long school, Long academic){
        log.info("Inside getAbsentSummaryGradewise");
        try{
            boolean hasAny = attendanceRepository.existsAnyAttendanceForToday(school, academic)>0;
            if(!hasAny){
                return new ArrayList<>();
            }
            List<Object[]> results = academicStudentRepository.getGradeWiseAttendanceSummary(school, academic);
            List<Map<String, Object>> summaries = new ArrayList<>();
            if(!results.isEmpty()){
                for (Object[] row : results) {
                    Map<String, Object> summary = new HashMap<>();
                    /*String className = (String) row[0];
                    Long total = ((Number) row[1]).longValue();
                    Long present = ((Number) row[2]).longValue();
                    Long absent = ((Number) row[3]).longValue();*/
                    summary.put("absentSummaryCount", row[3]);     // Absent Count
                    summary.put("presentSummaryCount", row[2]);     // Present Count
                    summary.put("totalSummaryCount", row[1]);     // Total Count
                    summary.put("gradeNameSummary", row[0]);     // Grade Name
                    summaries.add(summary);
                }
                return summaries;
            }
        }catch(Exception e){
            e.printStackTrace();
        }
        return new ArrayList<>();
    }

    public Map<String, Object> getAttendanceTrend7Days(Long schoolId, Long academicYearId) {
        log.info("Inside getAttendanceTrend7Days");
        Map<String, int[]> dayMap = new LinkedHashMap<>();
        DateTimeFormatter labelFmt = DateTimeFormatter.ofPattern("dd MMM");
        for (int i = 6; i >= 0; i--) {
            dayMap.put(LocalDate.now().minusDays(i).toString(), new int[]{0, 0});
        }
        try {
            List<Object[]> raw = academicStudentRepository.getAttendanceTrendLast7Days(schoolId, academicYearId);
            for (Object[] row : raw) {
                String date = row[0].toString().substring(0, 10);
                String gender = (String) row[1];
                int count = ((Number) row[2]).intValue();
                if (dayMap.containsKey(date)) {
                    int[] arr = dayMap.get(date);
                    if ("Male".equalsIgnoreCase(gender)) arr[0] = count;
                    else if ("Female".equalsIgnoreCase(gender)) arr[1] = count;
                }
            }
        } catch (Exception e) { e.printStackTrace(); }
        List<String> labels = new ArrayList<>();
        List<Integer> boys = new ArrayList<>();
        List<Integer> girls = new ArrayList<>();
        for (Map.Entry<String, int[]> e : dayMap.entrySet()) {
            labels.add(LocalDate.parse(e.getKey()).format(labelFmt));
            boys.add(e.getValue()[0]);
            girls.add(e.getValue()[1]);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("labels", labels);
        result.put("boys", boys);
        result.put("girls", girls);
        return result;
    }

    public int[] getBirthdayMonthDistribution(Long schoolId, Long academicYearId) {
        log.info("Inside getBirthdayMonthDistribution");
        int[] counts = new int[12];
        try {
            List<Object[]> raw = academicStudentRepository.getBirthdayDistributionByMonth(schoolId, academicYearId);
            for (Object[] row : raw) {
                int month = ((Number) row[0]).intValue();
                int count = ((Number) row[1]).intValue();
                if (month >= 1 && month <= 12) counts[month - 1] = count;
            }
        } catch (Exception e) { e.printStackTrace(); }
        return counts;
    }

    public Map<String, Object> toLeanAcademicStudentMap(AcademicStudent as) {
        log.info("Inside toLeanAcademicStudentMap");
        Map<String, Object> aMap = new HashMap<>();
        if (as == null) return aMap;
        aMap.put("id", as.getId());
        aMap.put("uuid", as.getUuid());
        aMap.put("classSrNo", as.getClassSrNo());
        aMap.put("migrationDate", as.getMigrationDate());
        aMap.put("status", as.getStatus() != null ? as.getStatus() : "");
        if (as.getSchool() != null) {
            aMap.put("school", Map.of("id", as.getSchool().getId(), "schoolName", as.getSchool().getSchoolName() != null ? as.getSchool().getSchoolName() : ""));
        }
        if (as.getGrade() != null) {
            aMap.put("grade", Map.of("id", as.getGrade().getId(), "gradeName", as.getGrade().getGradeName() != null ? as.getGrade().getGradeName() : ""));
        }
        if (as.getSection() != null) {
            aMap.put("section", Map.of("id", as.getSection().getId(), "sectionName", as.getSection().getSectionName() != null ? as.getSection().getSectionName() : ""));
        }
        if (as.getMedium() != null) {
            aMap.put("medium", Map.of("id", as.getMedium().getId(), "mediumName", as.getMedium().getMediumName() != null ? as.getMedium().getMediumName() : ""));
        }
        if (as.getStudent() != null) {
            Student s = as.getStudent();
            Map<String, Object> stuMap = new HashMap<>();
            stuMap.put("id",                   s.getId());
            stuMap.put("studentName",          s.getStudentName()          != null ? s.getStudentName()          : "");
            stuMap.put("fatherName",            s.getFatherName()            != null ? s.getFatherName()            : "");
            stuMap.put("motherName",            s.getMotherName()            != null ? s.getMotherName()            : "");
            stuMap.put("psrn",            s.getPsrn()            != null ? s.getPsrn()            : "");
            stuMap.put("dob",                   s.getDob());
            stuMap.put("gender",                s.getGender()                != null ? s.getGender()                : "");
            stuMap.put("mobile1",               s.getMobile1()               != null ? s.getMobile1()               : "");
            stuMap.put("mobile2",               s.getMobile2()               != null ? s.getMobile2()               : "");
            stuMap.put("religion",              s.getReligion()              != null ? s.getReligion()              : "");
            stuMap.put("address",               buildFullAddress(s));
            stuMap.put("landmark",              s.getLandmark()              != null ? s.getLandmark()              : "");
            stuMap.put("distanceFromSchool",    s.getDistanceFromSchool()!=null ? s.getDistanceFromSchool() : 0 );
            stuMap.put("aadharNo",              s.getAadharNo()              != null ? s.getAadharNo()              : "");
            stuMap.put("apaarNo",               s.getApaarId()               != null ? s.getApaarId()               : "");
            stuMap.put("penNo",                 s.getPenNo()                 != null ? s.getPenNo()                 : "");
            stuMap.put("bloodGroup",            s.getBloodGroup()            != null ? s.getBloodGroup()            : "");
            // Height/weight are sourced from student_health_info (keyed by this exact
            // AcademicStudent enrollment, "as"), NOT from Student, which no longer
            // carries these values (feature: student health info).
            Optional<com.smsweb.sms.models.mobile.StudentHealthInfo> healthInfo = studentHealthInfoService.getByAcademicStudentId(as.getId());
            stuMap.put("height", healthInfo.map(com.smsweb.sms.models.mobile.StudentHealthInfo::getHeight).orElse(null));
            stuMap.put("weight", healthInfo.map(com.smsweb.sms.models.mobile.StudentHealthInfo::getWeight).orElse(null));
            stuMap.put("fatherQualification",   s.getFatherQualification()   != null ? s.getFatherQualification()   : "");
            stuMap.put("motherQualification",   s.getMotherQualification()   != null ? s.getMotherQualification()   : "");
            stuMap.put("accountNo",             s.getAccountNo()             != null ? s.getAccountNo()             : "");
            stuMap.put("ifscCode",              s.getIfscCode()              != null ? s.getIfscCode()              : "");
            stuMap.put("branchName",            s.getBranchName()            != null ? s.getBranchName()            : "");
            stuMap.put("status",                s.getStatus()                != null ? s.getStatus()                : "");
            if (s.getCast() != null)     stuMap.put("cast",     Map.of("castName",     s.getCast().getCastName()     != null ? s.getCast().getCastName()     : ""));
            if (s.getCategory() != null) stuMap.put("category", Map.of("categoryName", s.getCategory().getCategoryName() != null ? s.getCategory().getCategoryName() : ""));
            if (s.getBank() != null)     stuMap.put("bank",     Map.of("bankName",     s.getBank().getBankName()     != null ? s.getBank().getBankName()     : ""));
            aMap.put("student", stuMap);
        }
        return aMap;
    }

    /**
     * Search Alumni feature — full, read-only profile for ONE AcademicStudent record,
     * built fresh rather than reusing/extending toLeanAcademicStudentMap() above.
     * toLeanAcademicStudentMap() is shared by several other features (attendance,
     * discount lists, exam results...) with a deliberately small field set; growing it
     * here would risk changing payload shape those callers don't expect. This method
     * exists purely to back the Search Alumni profile view and mirrors the same field
     * set already shown (read-only) on show-student.html.
     *
     * Health info (height/weight/health & eye issue) is resolved directly from
     * student_health_info for THIS EXACT AcademicStudent enrollment — not the
     * student's current/active enrollment — since an alumni lookup is explicitly about
     * a past session's record, which may differ from wherever the student is enrolled
     * (or not enrolled) today.
     */
    public Map<String, Object> buildAlumniProfileMap(AcademicStudent as) {
        log.info("Inside buildAlumniProfileMap");
        Map<String, Object> aMap = new HashMap<>();
        if (as == null || as.getStudent() == null) return aMap;

        aMap.put("id", as.getId());
        aMap.put("uuid", as.getUuid());
        aMap.put("classSrNo", as.getClassSrNo());
        aMap.put("status", as.getStatus() != null ? as.getStatus() : "");
        if (as.getSchool() != null) {
            aMap.put("school", Map.of("id", as.getSchool().getId(), "schoolName", as.getSchool().getSchoolName() != null ? as.getSchool().getSchoolName() : ""));
        }
        if (as.getAcademicYear() != null) {
            aMap.put("academicYear", Map.of("id", as.getAcademicYear().getId(), "sessionFormat", as.getAcademicYear().getSessionFormat() != null ? as.getAcademicYear().getSessionFormat() : ""));
        }
        if (as.getGrade() != null) {
            aMap.put("grade", Map.of("id", as.getGrade().getId(), "gradeName", as.getGrade().getGradeName() != null ? as.getGrade().getGradeName() : ""));
        }
        if (as.getSection() != null) {
            aMap.put("section", Map.of("id", as.getSection().getId(), "sectionName", as.getSection().getSectionName() != null ? as.getSection().getSectionName() : ""));
        }
        if (as.getMedium() != null) {
            aMap.put("medium", Map.of("id", as.getMedium().getId(), "mediumName", as.getMedium().getMediumName() != null ? as.getMedium().getMediumName() : ""));
        }

        Student s = as.getStudent();
        Map<String, Object> stuMap = new HashMap<>();
        stuMap.put("studentName",          s.getStudentName()          != null ? s.getStudentName()          : "");
        stuMap.put("fatherName",           s.getFatherName()           != null ? s.getFatherName()           : "");
        stuMap.put("fatherQualification",  s.getFatherQualification()  != null ? s.getFatherQualification()  : "");
        stuMap.put("motherName",           s.getMotherName()           != null ? s.getMotherName()           : "");
        stuMap.put("motherQualification",  s.getMotherQualification()  != null ? s.getMotherQualification()  : "");
        stuMap.put("dob",                  s.getDob());
        stuMap.put("gender",               s.getGender()                != null ? s.getGender()                : "");
        stuMap.put("religion",             s.getReligion()               != null ? s.getReligion()               : "");
        stuMap.put("nationality",          s.getNationality()           != null ? s.getNationality()           : "");
        stuMap.put("bloodGroup",           s.getBloodGroup()            != null ? s.getBloodGroup()            : "");
        stuMap.put("bodyType",             s.getBodyType()              != null ? s.getBodyType()              : "");
        stuMap.put("description",          s.getDescription()           != null ? s.getDescription()           : "");
        stuMap.put("psrn",                 s.getPsrn()                  != null ? s.getPsrn()                  : "");
        stuMap.put("penNo",                s.getPenNo()                 != null ? s.getPenNo()                 : "");
        stuMap.put("apaarNo",              s.getApaarId()               != null ? s.getApaarId()               : "");
        stuMap.put("pic",                  s.getPic());
        if (s.getCategory() != null) stuMap.put("category", Map.of("categoryName", s.getCategory().getCategoryName() != null ? s.getCategory().getCategoryName() : ""));
        if (s.getCast() != null)     stuMap.put("cast",     Map.of("castName",     s.getCast().getCastName()     != null ? s.getCast().getCastName()     : ""));

        // Contact
        stuMap.put("address",              s.getAddress()               != null ? s.getAddress()               : "");
        stuMap.put("landmark",             s.getLandmark()              != null ? s.getLandmark()              : "");
        stuMap.put("pincode",              s.getPincode()               != null ? s.getPincode()               : "");
        stuMap.put("mobile1",              s.getMobile1()               != null ? s.getMobile1()               : "");
        stuMap.put("mobile2",              s.getMobile2()               != null ? s.getMobile2()               : "");
        stuMap.put("email",                (s.getUserEntity() != null && s.getUserEntity().getEmail() != null) ? s.getUserEntity().getEmail() : "");
        if (s.getProvince() != null) stuMap.put("province", Map.of("provinceName", s.getProvince().getProvinceName() != null ? s.getProvince().getProvinceName() : ""));
        if (s.getCity() != null)     stuMap.put("city",     Map.of("cityName",     s.getCity().getCityName()     != null ? s.getCity().getCityName()     : ""));

        // Previous academic / exit details
        stuMap.put("previousSchool",       s.getPreviousSchool()        != null ? s.getPreviousSchool()        : "");
        stuMap.put("previousClass",        s.getPreviousClass()         != null ? s.getPreviousClass()         : "");
        stuMap.put("tcNo",                 s.getTcNo()                  != null ? s.getTcNo()                  : "");
        stuMap.put("removalCause",         s.getRemovalCause()          != null ? s.getRemovalCause()          : "");
        stuMap.put("passingYear",          s.getPassingYear());

        // Emergency contact
        stuMap.put("personName",           s.getPersonName()            != null ? s.getPersonName()            : "");
        stuMap.put("personContact",        s.getPersonContact()         != null ? s.getPersonContact()         : "");

        // Health info for THIS exact enrollment (student_health_info keyed by AcademicStudent.id)
        Optional<com.smsweb.sms.models.mobile.StudentHealthInfo> healthInfo = studentHealthInfoService.getByAcademicStudentId(as.getId());
        stuMap.put("height", healthInfo.map(com.smsweb.sms.models.mobile.StudentHealthInfo::getHeight).orElse(null));
        stuMap.put("weight", healthInfo.map(com.smsweb.sms.models.mobile.StudentHealthInfo::getWeight).orElse(null));

        aMap.put("student", stuMap);
        return aMap;
    }

    /**
     * Full address (street address + city, in caps) shown in the "Student List (Session)"
     * report — same composition as the birth certificate. Skips appending the city if
     * that name is already present somewhere in the free-text address (common when the
     * address was originally typed as "village, district") to avoid showing the same
     * place name twice.
     */
    private String buildFullAddress(Student student) {
        if (student == null) return "";
        String rawAddress = student.getAddress() != null ? student.getAddress().trim() : "";
        String addressLower = rawAddress.toLowerCase();
        StringBuilder sb = new StringBuilder(rawAddress);

        if (student.getCity() != null && student.getCity().getCityName() != null && !student.getCity().getCityName().isBlank()) {
            String cityName = student.getCity().getCityName().trim();
            if (!addressLower.contains(cityName.toLowerCase())) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(cityName.toUpperCase());
            }
        }
        return sb.toString();
    }

}
